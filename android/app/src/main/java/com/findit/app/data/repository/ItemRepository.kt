package com.findit.app.data.repository

import android.net.Uri
import com.findit.app.domain.model.Item
import com.findit.app.domain.model.ItemType
import kotlinx.coroutines.flow.Flow

interface ItemRepository {
    fun getAllItems(): Flow<List<Item>>
    fun getItemById(id: String): Flow<Item?>

    /**
     * Loads a bounded set of active reports of [type] for matching.
     * Implementations should filter on the server where possible.
     */
    suspend fun getMatchCandidates(type: ItemType, limit: Long = 200L): List<Item>

    suspend fun uploadItemImage(itemId: String, imageUri: Uri): String
    suspend fun reportItem(item: Item)
}