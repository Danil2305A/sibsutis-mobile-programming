package com.example.bugs.duel

import com.google.firebase.Firebase
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.ValueEventListener
import com.google.firebase.database.database
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

enum class PlayerRole(val key: String) {
    HOST("host"),
    GUEST("guest");

    companion object {
        fun fromIsHost(isHost: Boolean): PlayerRole = if (isHost) HOST else GUEST
    }
}

class DuelRepository {
    private val roomsRef: DatabaseReference =
        Firebase.database.getReference("duel_rooms")

    private var activeDisconnectRef: DatabaseReference? = null

    private suspend fun generateUniqueRoomCode(): String {
        repeat(15) {
            val candidate = Random.nextInt(1_000, 10_000).toString()
            if (!roomsRef.child(candidate).get().await().exists()) {
                return candidate
            }
        }
        repeat(15) {
            val candidate = Random.nextInt(100_000, 1_000_000).toString()
            if (!roomsRef.child(candidate).get().await().exists()) {
                return candidate
            }
        }

        throw IllegalStateException("Не удалось сгенерировать свободный код комнаты, попробуйте ещё раз")
    }

    suspend fun createRoom(hostName: String, config: DuelConfig): String {
        val code = generateUniqueRoomCode()
        val room = DuelRoom(
            roomCode = code,
            status = DuelStatus.WAITING,
            createdAt = System.currentTimeMillis(),
            config = config,
            host = DuelPlayerState(
                name = hostName,
                connected = true,
                timeLeft = config.turnDuration
            ),
            guest = null
        )

        val roomRef = roomsRef.child(code)
        roomRef.setValue(room).await()
        registerDisconnectHandler(code, isHost = true)
        return code
    }

    suspend fun joinRoom(roomCode: String, guestName: String): Result<DuelRoom> {
        val cleanCode = roomCode.trim()
        val roomRef = roomsRef.child(cleanCode)
        val snapshot = roomRef.get().await()

        if (!snapshot.exists()) {
            return Result.failure(IllegalStateException("Комната с кодом $cleanCode не найдена"))
        }

        val room = snapshot.getValue(DuelRoom::class.java)
            ?: return Result.failure(IllegalStateException("Ошибка чтения данных комнаты"))

        if (room.status != DuelStatus.WAITING || room.guest != null) {
            return Result.failure(IllegalStateException("Комната уже заполнена или игра началась"))
        }

        val guestState = DuelPlayerState(
            name = guestName,
            connected = true,
            timeLeft = room.config.turnDuration
        )

        val updates = mapOf(
            "guest" to guestState,
            "status" to DuelStatus.HOST_TURN
        )
        roomRef.updateChildren(updates).await()
        registerDisconnectHandler(cleanCode, isHost = false)
        return Result.success(room)
    }

    fun observeRoom(roomCode: String): Flow<DuelRoom?> = callbackFlow {
        val roomRef = roomsRef.child(roomCode)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.getValue(DuelRoom::class.java))
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        roomRef.addValueEventListener(listener)
        awaitClose { roomRef.removeEventListener(listener) }
    }

    suspend fun updatePlayerProgress(
        roomCode: String,
        isHost: Boolean,
        score: Int,
        hits: Int,
        misses: Int,
        timeLeft: Int,
        fieldSnapshot: DuelFieldSnapshot,
    ) {
        val role = PlayerRole.fromIsHost(isHost)

        val updates = mapOf(
            "${role.key}/score" to score,
            "${role.key}/hits" to hits,
            "${role.key}/misses" to misses,
            "${role.key}/timeLeft" to timeLeft,
            "${role.key}/lastSeen" to System.currentTimeMillis(),
            "liveField" to fieldSnapshot,
        )
        roomsRef.child(roomCode).updateChildren(updates).await()
    }

    suspend fun finishTurn(
        roomCode: String,
        isHost: Boolean,
        opponentFinished: Boolean,
        finalScore: Int,
        finalHits: Int,
        finalMisses: Int,
    ) {
        val role = PlayerRole.fromIsHost(isHost)
        val nextStatus = when {
            opponentFinished -> DuelStatus.FINISHED
            isHost -> DuelStatus.GUEST_TURN
            else -> DuelStatus.HOST_TURN
        }

        val updates = mapOf(
            "${role.key}/score" to finalScore,
            "${role.key}/hits" to finalHits,
            "${role.key}/misses" to finalMisses,
            "${role.key}/timeLeft" to 0,
            "${role.key}/finishedTurn" to true,
            "liveField" to DuelFieldSnapshot(),
            "status" to nextStatus,
        )
        roomsRef.child(roomCode).updateChildren(updates).await()
    }


    suspend fun requestRematch(roomCode: String, isHost: Boolean) {
        val role = PlayerRole.fromIsHost(isHost)
        roomsRef.child(roomCode).updateChildren(
            mapOf("${role.key}/rematchReady" to true)
        ).await()
    }

    suspend fun startRematch(room: DuelRoom, newSeed: Long) {
        val nextMatchNumber = room.matchNumber + 1
        val firstTurnStatus = if (nextMatchNumber % 2 == 0) {
            DuelStatus.GUEST_TURN
        } else {
            DuelStatus.HOST_TURN
        }

        val updates = mapOf(
            "matchNumber" to nextMatchNumber,
            "status" to firstTurnStatus,
            "config/seed" to newSeed,
            "liveField" to DuelFieldSnapshot(),
            "host/score" to 0,
            "host/hits" to 0,
            "host/misses" to 0,
            "host/timeLeft" to room.config.turnDuration,
            "host/finishedTurn" to false,
            "host/rematchReady" to false,
            "guest/score" to 0,
            "guest/hits" to 0,
            "guest/misses" to 0,
            "guest/timeLeft" to room.config.turnDuration,
            "guest/finishedTurn" to false,
            "guest/rematchReady" to false,
        )
        roomsRef.child(room.roomCode).updateChildren(updates).await()
    }

    suspend fun abortRoom(roomCode: String, isHost: Boolean) {
        val role = PlayerRole.fromIsHost(isHost)

        cleanupDisconnectHandler()

        roomsRef.child(roomCode).updateChildren(
            mapOf(
                "${role.key}/connected" to false,
                "status" to DuelStatus.ABORTED
            )
        ).await()
    }

    fun cleanupDisconnectHandler() {
        activeDisconnectRef?.onDisconnect()?.cancel()
        activeDisconnectRef = null
    }

    private fun registerDisconnectHandler(roomCode: String, isHost: Boolean) {
        activeDisconnectRef?.onDisconnect()?.cancel()
        val role = PlayerRole.fromIsHost(isHost)
        val connRef = roomsRef.child(roomCode).child("${role.key}/connected")
        connRef.onDisconnect().setValue(false)
        activeDisconnectRef = connRef
    }

    fun observeOwnConnection(): Flow<Boolean> = callbackFlow {
        val connectedRef = Firebase.database.getReference(".info/connected")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.getValue(Boolean::class.java) ?: false)
            }

            override fun onCancelled(error: DatabaseError) {
                trySend(false)
            }
        }
        connectedRef.addValueEventListener(listener)
        awaitClose { connectedRef.removeEventListener(listener) }
    }

    suspend fun restoreConnection(roomCode: String, isHost: Boolean) {
        val role = PlayerRole.fromIsHost(isHost)
        registerDisconnectHandler(roomCode, isHost)
        roomsRef.child(roomCode).updateChildren(
            mapOf("${role.key}/connected" to true)
        ).await()
    }

    suspend fun claimTechnicalWin(roomCode: String, winnerIsHost: Boolean) {
        val winnerRole = PlayerRole.fromIsHost(winnerIsHost).key
        cleanupDisconnectHandler()
        roomsRef.child(roomCode).updateChildren(
            mapOf(
                "status" to DuelStatus.FINISHED,
                "winnerRole" to winnerRole,
                "liveField" to DuelFieldSnapshot()
            )
        ).await()
    }

    suspend fun sendHeartbeat(roomCode: String, isHost: Boolean) {
        val role = PlayerRole.fromIsHost(isHost)
        roomsRef.child(roomCode).updateChildren(
            mapOf(
                "${role.key}/lastSeen" to System.currentTimeMillis(),
                "${role.key}/connected" to true
            )
        ).await()
    }

}
