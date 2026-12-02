package com.example.smartpet.repository

import com.example.smartpet.model.FeedingLog
import com.example.smartpet.model.SmartPetData
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions

class SmartPetRepository {

    private val db = FirebaseFirestore.getInstance()
    private val telemetryRef = db.collection("smartpet").document("telemetry")
    private val historyRef = telemetryRef.collection("feeding_history")

    fun observePetData(
        onDataChanged: (SmartPetData) -> Unit
    ): ListenerRegistration {
        return telemetryRef.addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
            val data = snapshot.toObject(SmartPetData::class.java) ?: SmartPetData()
            onDataChanged(data)
        }
    }

    fun observeFeedingHistory(
        onDataChanged: (List<FeedingLog>) -> Unit
    ): ListenerRegistration {
        return historyRef
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(10)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val logs = snapshot.documents.mapNotNull { it.toObject(FeedingLog::class.java) }
                onDataChanged(logs)
            }
    }

    fun getPetData(): Task<DocumentSnapshot> {
        return telemetryRef.get()
    }

    fun updatePetData(updates: Map<String, Any>): Task<Void> {
        return telemetryRef.set(updates, SetOptions.merge())
    }

    fun addFeedingLog(type: String, amount: String): Task<*> {
        val docRef = historyRef.document()
        val log = FeedingLog(
            id = docRef.id,
            type = type,
            amount = amount,
            timestamp = System.currentTimeMillis()
        )
        return docRef.set(log)
    }

    fun removePetDataListener(listener: ListenerRegistration?) {
        listener?.remove()
    }

    fun removeHistoryListener(listener: ListenerRegistration?) {
        listener?.remove()
    }
}