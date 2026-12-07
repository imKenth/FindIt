package com.findit.app.data.repository

import android.net.Uri
import com.findit.app.FindItApplication
import com.findit.app.domain.model.Item
import com.findit.app.domain.model.ItemStatus
import com.findit.app.domain.model.ItemType
import com.findit.app.domain.model.effectiveDateMillis
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreRepositoryImpl(
    private val firestore: FirebaseFirestore = try {
        FirebaseFirestore.getInstance()
    } catch (e: Exception) {
        FirebaseFirestore.getInstance(com.google.firebase.FirebaseApp.getInstance())
    }
) : ItemRepository {

    private val itemsCollection by lazy { firestore.collection("items") }

    override fun getAllItems(): Flow<List<Item>> {
        return try {
            itemsCollection.snapshots().map { snapshot ->
                val remoteItems = snapshot.toObjects(Item::class.java)
                remoteItems.sortedByDescending { it.effectiveDateMillis() ?: Long.MIN_VALUE }
            }.catch {
                emit(emptyList())
            }
        } catch (e: Exception) {
            flowOf(emptyList())
        }
    }

    override fun getItemById(id: String): Flow<Item?> {
        return try {
            itemsCollection.document(id).snapshots().map { snapshot ->
                snapshot.toObject(Item::class.java)
            }.catch {
                emit(null)
            }
        } catch (e: Exception) {
            flowOf(null)
        }
    }

    /**
     * Server-side candidate query: only active reports of the opposite type are
     * downloaded. A composite index on (type, status) is required; see
     * firebase/firestore.indexes.json.
     *
     * The limit keeps matching reads bounded. Old documents are still supported
     * because the query only relies on the type/status fields that legacy reports
     * already have.
     */
    override suspend fun getMatchCandidates(type: ItemType, limit: Long): List<Item> {
        val status = if (type == ItemType.LOST) ItemStatus.LOST else ItemStatus.FOUND
        return itemsCollection
            .whereEqualTo("type", type.name)
            .whereEqualTo("status", status.name)
            .limit(limit)
            .get()
            .await()
            .documents
            .mapNotNull { document ->
                document.toObject(Item::class.java)?.let { item ->
                    // Older documents may not contain an id field; the document
                    // id is the canonical identifier.
                    if (item.id.isBlank()) item.copy(id = document.id) else item
                }
            }
    }

    override suspend fun reportItem(item: Item) {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("You must be signed in to report an item.")
        user.reload().await()
        val refreshedUser = FirebaseAuth.getInstance().currentUser ?: user
        refreshedUser.getIdToken(true).await()
        val email = refreshedUser.email?.takeIf(String::isNotBlank)
            ?: throw IllegalStateException("Your account does not have an email address.")

        // Ownership is derived from the authenticated token, never from
        // caller-supplied values, so a report cannot be created for someone else.
        val securedItem = item.copy(
            reportedBy = if (item.reportedBy.isBlank()) refreshedUser.displayName ?: email.substringBefore("@") else item.reportedBy,
            reportedById = email,
            reportedByUid = refreshedUser.uid
        )

        val batch = firestore.batch()
        val itemRef = if (securedItem.id.isNotEmpty()) {
            itemsCollection.document(securedItem.id)
        } else {
            itemsCollection.document()
        }

        batch.set(itemRef, securedItem)

        // Initialize private details subcollection
        val privateDetailsRef = itemRef.collection("private").document("details")
        batch.set(privateDetailsRef, mapOf(
            "itemId" to itemRef.id,
            "reporterUid" to user.uid
        ))

        batch.commit().await()
    }

    override suspend fun uploadItemImage(itemId: String, imageUri: Uri): String {
        val userId = FirebaseAuth.getInstance().currentUser?.uid
            ?: throw IllegalStateException("You must be signed in to upload an item photo.")
        return CloudinaryImageUploader.upload(
            imageUri,
            FindItApplication.instance.contentResolver,
            "item_${userId}_$itemId"
        )
    }
}
