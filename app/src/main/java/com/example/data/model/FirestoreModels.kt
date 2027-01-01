package com.example.data.model

import android.util.Log
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class PredictionAuditRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fixtureId: String = "",
    val competitionId: String = "",
    val competitionName: String = "",
    val homeTeam: String = "",
    val awayTeam: String = "",
    val kickoffIso: String = "",
    val modelVersion: String = "EFIS-v1.0-hybrid",
    val probHome: Double = 0.0,
    val probDraw: Double = 0.0,
    val probAway: Double = 0.0,
    val expectedHomeGoals: Double = 0.0,
    val expectedAwayGoals: Double = 0.0,
    val bttsProb: Double = 0.0,
    val over25Prob: Double = 0.0,
    val confidenceTier: String = "LOW",
    val disagreementScore: Double = 0.0,
    val inputSnapshot: String = "",
    val aiExplanation: String? = null,
    val status: String = "PENDING",
    val actualHomeScore: Long? = null,
    val actualAwayScore: Long? = null,
    val actualOutcome: String? = null,
    val brierScore: Double? = null,
    val logLoss: Double? = null,
    val predictionError: String? = null,
    @ServerTimestamp val auditedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isAudited: Boolean get() = status == "AUDITED"
    val predictedOutcome: String
        get() = when {
            probHome >= probDraw && probHome >= probAway -> "HOME"
            probAway >= probHome && probAway >= probDraw -> "AWAY"
            else -> "DRAW"
        }
}

@Keep
@IgnoreExtraProperties
data class WatchlistTeamRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val teamName: String = "",
    val competitionId: String = "",
    val competitionName: String = "",
    val badgeUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPreferenceRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val darkTheme: Boolean = true,
    val preferredRegion: String = "ALL",
    val defaultModelEngine: String = "ENSEMBLE",
    val monteCarloIterations: Long = 5000L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
