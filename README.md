
# FindIt

FindIt runs its claim, conversation, message, and in-app notification workflows
with Firebase Authentication and Firestore on the Spark plan. Claim submission
uses an atomic Firestore batch; it does not require or call Firebase Functions.

Firestore snapshots provide real-time updates while the app is open or
backgrounded. They do not provide OS background push delivery. Automatic push
delivery while the application is closed requires an additional trusted backend
plus Firebase Messaging; that backend was intentionally not deployed for Spark.
