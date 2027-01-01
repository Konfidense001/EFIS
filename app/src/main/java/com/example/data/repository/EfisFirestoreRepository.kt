package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.MatchFixture
import com.example.data.model.OperationType
import com.example.data.model.PredictionAuditRecord
import com.example.data.model.UserPreferenceRecord
import com.example.data.model.WatchlistTeamRecord
import com.example.data.model.handleFirestoreError
import com.example.engine.EfisIntelligenceEngine
import com.example.engine.FullMatchForecast
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class EfisFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun sanitizeDocId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank { "doc_default" }

    fun observeAudits(userId: String): Flow<List<PredictionAuditRecord>> = flow {
        val path = "users/$userId/prediction_audits"
        emitAll(
            db.collection("users").document(userId).collection("prediction_audits")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PredictionAuditRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeWatchlist(userId: String): Flow<List<WatchlistTeamRecord>> = flow {
        val path = "users/$userId/watchlist"
        emitAll(
            db.collection("users").document(userId).collection("watchlist")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        WatchlistTeamRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePreferences(userId: String): Flow<UserPreferenceRecord?> = flow {
        val path = "users/$userId/preferences/default"
        emitAll(
            db.collection("users").document(userId).collection("preferences").document("default")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserPreferenceRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun lockPreKickoffPrediction(
        userId: String,
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        aiExplanation: String? = null
    ): Result<String> {
        val docId = sanitizeDocId("pred_${fixture.id}")
        val path = "users/$userId/prediction_audits/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val docRef = db.collection("users").document(uid)
                .collection("prediction_audits").document(docId)

            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "fixtureId" to fixture.id.take(128),
                "competitionId" to fixture.competitionSlug.take(64),
                "competitionName" to fixture.competitionName.take(120),
                "homeTeam" to fixture.homeTeam.name.take(100),
                "awayTeam" to fixture.awayTeam.name.take(100),
                "kickoffIso" to fixture.kickoffIso.take(40),
                "modelVersion" to forecast.modelVersion.take(40),
                "probHome" to forecast.calibratedProbs.home.coerceIn(0.0, 1.0),
                "probDraw" to forecast.calibratedProbs.draw.coerceIn(0.0, 1.0),
                "probAway" to forecast.calibratedProbs.away.coerceIn(0.0, 1.0),
                "expectedHomeGoals" to forecast.expectedHomeGoals.coerceIn(0.0, 12.0),
                "expectedAwayGoals" to forecast.expectedAwayGoals.coerceIn(0.0, 12.0),
                "bttsProb" to forecast.bttsProb.coerceIn(0.0, 1.0),
                "over25Prob" to forecast.over25Prob.coerceIn(0.0, 1.0),
                "confidenceTier" to forecast.confidenceTier,
                "disagreementScore" to forecast.disagreementJsDiv.coerceIn(0.0, 1.0),
                "inputSnapshot" to forecast.inputSnapshot.take(1450),
                "aiExplanation" to aiExplanation?.take(2900)?.takeIf { it.isNotBlank() },
                "status" to "PENDING",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun attachAiExplanationOnce(
        userId: String,
        auditId: String,
        explanation: String
    ): Result<Unit> {
        val path = "users/$userId/prediction_audits/$auditId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val trimmed = explanation.trim().take(2900)
            require(trimmed.isNotBlank()) { "Explanation must not be blank." }
            db.collection("users").document(uid)
                .collection("prediction_audits").document(auditId)
                .update(
                    mapOf(
                        "aiExplanation" to trimmed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Engine H immutable settlement: transitions PENDING -> AUDITED once with verified result.
     * Security rules permanently block any subsequent update or deletion.
     */
    suspend fun settlePredictionAudit(
        userId: String,
        audit: PredictionAuditRecord,
        actualHomeScore: Int,
        actualAwayScore: Int
    ): Result<Unit> {
        val path = "users/$userId/prediction_audits/${audit.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(!audit.isAudited) { "Prediction is already terminally audited and immutable." }
            val outcome = when {
                actualHomeScore > actualAwayScore -> "HOME"
                actualAwayScore > actualHomeScore -> "AWAY"
                else -> "DRAW"
            }
            val brier = EfisIntelligenceEngine.calculateBrierScore(
                audit.probHome, audit.probDraw, audit.probAway, outcome
            )
            val logLoss = EfisIntelligenceEngine.calculateLogLoss(
                audit.probHome, audit.probDraw, audit.probAway, outcome
            )
            val errorLabel = if (audit.predictedOutcome == outcome) "CORRECT" else "MISS"

            db.collection("users").document(uid)
                .collection("prediction_audits").document(audit.id)
                .update(
                    mapOf(
                        "status" to "AUDITED",
                        "actualHomeScore" to actualHomeScore.coerceIn(0, 30),
                        "actualAwayScore" to actualAwayScore.coerceIn(0, 30),
                        "actualOutcome" to outcome,
                        "brierScore" to brier.coerceIn(0.0, 2.0),
                        "logLoss" to logLoss.coerceIn(0.0, 20.0),
                        "predictionError" to errorLabel,
                        "auditedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePendingAudit(userId: String, auditId: String): Result<Unit> {
        val path = "users/$userId/prediction_audits/$auditId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            db.collection("users").document(uid)
                .collection("prediction_audits").document(auditId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleWatchlistTeam(
        userId: String,
        teamIdRaw: String,
        teamName: String,
        competitionId: String,
        competitionName: String,
        badgeUrl: String?,
        currentlyWatched: Boolean
    ): Result<Unit> {
        val docId = sanitizeDocId(teamIdRaw)
        val path = "users/$userId/watchlist/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = db.collection("users").document(uid).collection("watchlist").document(docId)
            if (currentlyWatched) {
                ref.delete().await()
            } else {
                val payload = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "teamName" to teamName.take(100),
                    "competitionId" to competitionId.take(64),
                    "competitionName" to competitionName.take(120),
                    "badgeUrl" to badgeUrl?.take(500)?.takeIf { it.isNotBlank() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (currentlyWatched) OperationType.DELETE else OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun savePreferences(
        userId: String,
        darkTheme: Boolean,
        preferredRegion: String,
        defaultModelEngine: String,
        monteCarloIterations: Int,
        exists: Boolean
    ): Result<Unit> {
        val path = "users/$userId/preferences/default"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = db.collection("users").document(uid).collection("preferences").document("default")
            val safeIter = monteCarloIterations.coerceIn(1000, 25000)
            if (exists) {
                ref.update(
                    mapOf(
                        "darkTheme" to darkTheme,
                        "preferredRegion" to preferredRegion.take(40),
                        "defaultModelEngine" to defaultModelEngine.take(40),
                        "monteCarloIterations" to safeIter,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "darkTheme" to darkTheme,
                        "preferredRegion" to preferredRegion.take(40),
                        "defaultModelEngine" to defaultModelEngine.take(40),
                        "monteCarloIterations" to safeIter,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
