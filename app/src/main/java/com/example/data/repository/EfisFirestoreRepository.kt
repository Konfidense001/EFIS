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
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date

class EfisFirestoreRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = null,
    private val localContext: Context? = null
) {
    companion object {
        fun create(context: Context): EfisFirestoreRepository {
            val appCtx = context.applicationContext
            return if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
                val dbId = appCtx.getString(R.string.firestore_database_id)
                EfisFirestoreRepository(
                    db = FirebaseFirestore.getInstance(dbId),
                    auth = Firebase.auth,
                    localContext = appCtx
                )
            } else {
                EfisFirestoreRepository(
                    db = null,
                    auth = null,
                    localContext = appCtx
                )
            }
        }
    }

    constructor(context: Context) : this(
        db = if (FirebaseApp.getApps(context.applicationContext).isNotEmpty()) {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        } else null,
        auth = if (FirebaseApp.getApps(context.applicationContext).isNotEmpty()) Firebase.auth else null,
        localContext = context.applicationContext
    )

    private val useCloud: Boolean get() = db != null && auth != null

    private val localLock = Any()
    private val localAuditsFlow by lazy { MutableStateFlow(loadLocalAudits()) }
    private val localWatchlistFlow by lazy { MutableStateFlow(loadLocalWatchlist()) }
    private val localPrefsFlow by lazy { MutableStateFlow(loadLocalPrefs()) }

    private fun requireUserId(): String {
        val currentAuth = auth
            ?: throw IllegalStateException("Firebase Auth is not initialized.")
        return currentAuth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun sanitizeDocId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank { "doc_default" }

    fun observeAudits(userId: String): Flow<List<PredictionAuditRecord>> {
        if (!useCloud) return localAuditsFlow.asStateFlow()
        val firestore = db!!
        val firebaseAuth = auth!!
        val path = "users/$userId/prediction_audits"
        return flow {
            emitAll(
                firestore.collection("users").document(userId).collection("prediction_audits")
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
                        if (toLog != null && firebaseAuth.currentUser?.uid == userId) {
                            handleFirestoreError(toLog, OperationType.LIST, path)
                        }
                        throw error
                    }
            )
        }
    }

    fun observeWatchlist(userId: String): Flow<List<WatchlistTeamRecord>> {
        if (!useCloud) return localWatchlistFlow.asStateFlow()
        val firestore = db!!
        val firebaseAuth = auth!!
        val path = "users/$userId/watchlist"
        return flow {
            emitAll(
                firestore.collection("users").document(userId).collection("watchlist")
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
                        if (toLog != null && firebaseAuth.currentUser?.uid == userId) {
                            handleFirestoreError(toLog, OperationType.LIST, path)
                        }
                        throw error
                    }
            )
        }
    }

    fun observePreferences(userId: String): Flow<UserPreferenceRecord?> {
        if (!useCloud) return localPrefsFlow.asStateFlow()
        val firestore = db!!
        val firebaseAuth = auth!!
        val path = "users/$userId/preferences/default"
        return flow {
            emitAll(
                firestore.collection("users").document(userId).collection("preferences").document("default")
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
                        if (toLog != null && firebaseAuth.currentUser?.uid == userId) {
                            handleFirestoreError(toLog, OperationType.GET, path)
                        }
                        throw error
                    }
            )
        }
    }

    suspend fun lockPreKickoffPrediction(
        userId: String,
        fixture: MatchFixture,
        forecast: FullMatchForecast,
        aiExplanation: String? = null
    ): Result<String> {
        val docId = sanitizeDocId("pred_${fixture.id}")
        if (!useCloud) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    val now = Timestamp(Date())
                    val record = PredictionAuditRecord(
                        id = docId,
                        userId = userId,
                        fixtureId = fixture.id.take(128),
                        competitionId = fixture.competitionSlug.take(64),
                        competitionName = fixture.competitionName.take(120),
                        homeTeam = fixture.homeTeam.name.take(100),
                        awayTeam = fixture.awayTeam.name.take(100),
                        kickoffIso = fixture.kickoffIso.take(40),
                        modelVersion = forecast.modelVersion.take(40),
                        probHome = forecast.calibratedProbs.home.coerceIn(0.0, 1.0),
                        probDraw = forecast.calibratedProbs.draw.coerceIn(0.0, 1.0),
                        probAway = forecast.calibratedProbs.away.coerceIn(0.0, 1.0),
                        expectedHomeGoals = forecast.expectedHomeGoals.coerceIn(0.0, 12.0),
                        expectedAwayGoals = forecast.expectedAwayGoals.coerceIn(0.0, 12.0),
                        bttsProb = forecast.bttsProb.coerceIn(0.0, 1.0),
                        over25Prob = forecast.over25Prob.coerceIn(0.0, 1.0),
                        confidenceTier = forecast.confidenceTier,
                        disagreementScore = forecast.disagreementJsDiv.coerceIn(0.0, 1.0),
                        inputSnapshot = forecast.inputSnapshot.take(1450),
                        aiExplanation = aiExplanation?.take(2900)?.takeIf { it.isNotBlank() },
                        status = "PENDING",
                        createdAt = now,
                        updatedAt = now
                    )
                    synchronized(localLock) {
                        val updated = listOf(record) + localAuditsFlow.value.filterNot { it.id == docId }
                        saveLocalAudits(updated)
                        localAuditsFlow.value = updated
                    }
                    docId
                }
            }
        }
        val path = "users/$userId/prediction_audits/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val docRef = db!!.collection("users").document(uid)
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
        val trimmed = explanation.trim().take(2900)
        if (!useCloud) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    require(trimmed.isNotBlank()) { "Explanation must not be blank." }
                    synchronized(localLock) {
                        val updated = localAuditsFlow.value.map { rec ->
                            if (rec.id == auditId) rec.copy(aiExplanation = trimmed, updatedAt = Timestamp(Date())) else rec
                        }
                        saveLocalAudits(updated)
                        localAuditsFlow.value = updated
                    }
                }
            }
        }
        val path = "users/$userId/prediction_audits/$auditId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(trimmed.isNotBlank()) { "Explanation must not be blank." }
            db!!.collection("users").document(uid)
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

        if (!useCloud) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    require(!audit.isAudited) { "Prediction is already terminally audited and immutable." }
                    val now = Timestamp(Date())
                    synchronized(localLock) {
                        val updated = localAuditsFlow.value.map { rec ->
                            if (rec.id == audit.id) {
                                rec.copy(
                                    status = "AUDITED",
                                    actualHomeScore = actualHomeScore.coerceIn(0, 30).toLong(),
                                    actualAwayScore = actualAwayScore.coerceIn(0, 30).toLong(),
                                    actualOutcome = outcome,
                                    brierScore = brier.coerceIn(0.0, 2.0),
                                    logLoss = logLoss.coerceIn(0.0, 20.0),
                                    predictionError = errorLabel,
                                    auditedAt = now,
                                    updatedAt = now
                                )
                            } else rec
                        }
                        saveLocalAudits(updated)
                        localAuditsFlow.value = updated
                    }
                }
            }
        }

        val path = "users/$userId/prediction_audits/${audit.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(!audit.isAudited) { "Prediction is already terminally audited and immutable." }

            db!!.collection("users").document(uid)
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
        if (!useCloud) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    synchronized(localLock) {
                        val updated = localAuditsFlow.value.filterNot { it.id == auditId }
                        saveLocalAudits(updated)
                        localAuditsFlow.value = updated
                    }
                }
            }
        }
        val path = "users/$userId/prediction_audits/$auditId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            db!!.collection("users").document(uid)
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
        if (!useCloud) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    synchronized(localLock) {
                        val updated = if (currentlyWatched) {
                            localWatchlistFlow.value.filterNot { it.id == docId }
                        } else {
                            val now = Timestamp(Date())
                            val entry = WatchlistTeamRecord(
                                id = docId,
                                userId = userId,
                                teamName = teamName.take(100),
                                competitionId = competitionId.take(64),
                                competitionName = competitionName.take(120),
                                badgeUrl = badgeUrl?.take(500)?.takeIf { it.isNotBlank() },
                                createdAt = now,
                                updatedAt = now
                            )
                            listOf(entry) + localWatchlistFlow.value.filterNot { it.id == docId }
                        }
                        saveLocalWatchlist(updated)
                        localWatchlistFlow.value = updated
                    }
                }
            }
        }
        val path = "users/$userId/watchlist/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = db!!.collection("users").document(uid).collection("watchlist").document(docId)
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
        val safeIter = monteCarloIterations.coerceIn(1000, 25000)
        if (!useCloud) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    val now = Timestamp(Date())
                    val rec = UserPreferenceRecord(
                        id = "default",
                        userId = userId,
                        darkTheme = darkTheme,
                        preferredRegion = preferredRegion.take(40),
                        defaultModelEngine = defaultModelEngine.take(40),
                        monteCarloIterations = safeIter.toLong(),
                        createdAt = localPrefsFlow.value?.createdAt ?: now,
                        updatedAt = now
                    )
                    synchronized(localLock) {
                        saveLocalPrefs(rec)
                        localPrefsFlow.value = rec
                    }
                }
            }
        }
        val path = "users/$userId/preferences/default"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = db!!.collection("users").document(uid).collection("preferences").document("default")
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

    private fun localFile(name: String): File? =
        localContext?.filesDir?.let { File(it, name) }

    private fun loadLocalAudits(): List<PredictionAuditRecord> {
        val file = localFile("efis_local_audits.json") ?: return emptyList()
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PredictionAuditRecord(
                    id = o.optString("id"),
                    userId = o.optString("userId"),
                    fixtureId = o.optString("fixtureId"),
                    competitionId = o.optString("competitionId"),
                    competitionName = o.optString("competitionName"),
                    homeTeam = o.optString("homeTeam"),
                    awayTeam = o.optString("awayTeam"),
                    kickoffIso = o.optString("kickoffIso"),
                    modelVersion = o.optString("modelVersion", "EFIS-v1.0-hybrid"),
                    probHome = o.optDouble("probHome"),
                    probDraw = o.optDouble("probDraw"),
                    probAway = o.optDouble("probAway"),
                    expectedHomeGoals = o.optDouble("expectedHomeGoals"),
                    expectedAwayGoals = o.optDouble("expectedAwayGoals"),
                    bttsProb = o.optDouble("bttsProb"),
                    over25Prob = o.optDouble("over25Prob"),
                    confidenceTier = o.optString("confidenceTier", "LOW"),
                    disagreementScore = o.optDouble("disagreementScore"),
                    inputSnapshot = o.optString("inputSnapshot"),
                    aiExplanation = o.optString("aiExplanation").takeIf { it.isNotBlank() },
                    status = o.optString("status", "PENDING"),
                    actualHomeScore = if (o.has("actualHomeScore") && !o.isNull("actualHomeScore")) o.getLong("actualHomeScore") else null,
                    actualAwayScore = if (o.has("actualAwayScore") && !o.isNull("actualAwayScore")) o.getLong("actualAwayScore") else null,
                    actualOutcome = o.optString("actualOutcome").takeIf { it.isNotBlank() },
                    brierScore = if (o.has("brierScore") && !o.isNull("brierScore")) o.getDouble("brierScore") else null,
                    logLoss = if (o.has("logLoss") && !o.isNull("logLoss")) o.getDouble("logLoss") else null,
                    predictionError = o.optString("predictionError").takeIf { it.isNotBlank() },
                    createdAt = if (o.has("createdMs")) Timestamp(Date(o.getLong("createdMs"))) else null
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveLocalAudits(records: List<PredictionAuditRecord>) {
        val file = localFile("efis_local_audits.json") ?: return
        val arr = JSONArray()
        records.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("userId", r.userId)
                put("fixtureId", r.fixtureId)
                put("competitionId", r.competitionId)
                put("competitionName", r.competitionName)
                put("homeTeam", r.homeTeam)
                put("awayTeam", r.awayTeam)
                put("kickoffIso", r.kickoffIso)
                put("modelVersion", r.modelVersion)
                put("probHome", r.probHome)
                put("probDraw", r.probDraw)
                put("probAway", r.probAway)
                put("expectedHomeGoals", r.expectedHomeGoals)
                put("expectedAwayGoals", r.expectedAwayGoals)
                put("bttsProb", r.bttsProb)
                put("over25Prob", r.over25Prob)
                put("confidenceTier", r.confidenceTier)
                put("disagreementScore", r.disagreementScore)
                put("inputSnapshot", r.inputSnapshot)
                put("aiExplanation", r.aiExplanation ?: "")
                put("status", r.status)
                if (r.actualHomeScore != null) put("actualHomeScore", r.actualHomeScore)
                if (r.actualAwayScore != null) put("actualAwayScore", r.actualAwayScore)
                put("actualOutcome", r.actualOutcome ?: "")
                if (r.brierScore != null) put("brierScore", r.brierScore)
                if (r.logLoss != null) put("logLoss", r.logLoss)
                put("predictionError", r.predictionError ?: "")
                put("createdMs", r.createdAt?.toDate()?.time ?: System.currentTimeMillis())
            })
        }
        file.writeText(arr.toString())
    }

    private fun loadLocalWatchlist(): List<WatchlistTeamRecord> {
        val file = localFile("efis_local_watchlist.json") ?: return emptyList()
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                WatchlistTeamRecord(
                    id = o.optString("id"),
                    userId = o.optString("userId"),
                    teamName = o.optString("teamName"),
                    competitionId = o.optString("competitionId"),
                    competitionName = o.optString("competitionName"),
                    badgeUrl = o.optString("badgeUrl").takeIf { it.isNotBlank() }
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveLocalWatchlist(records: List<WatchlistTeamRecord>) {
        val file = localFile("efis_local_watchlist.json") ?: return
        val arr = JSONArray()
        records.forEach { w ->
            arr.put(JSONObject().apply {
                put("id", w.id)
                put("userId", w.userId)
                put("teamName", w.teamName)
                put("competitionId", w.competitionId)
                put("competitionName", w.competitionName)
                put("badgeUrl", w.badgeUrl ?: "")
            })
        }
        file.writeText(arr.toString())
    }

    private fun loadLocalPrefs(): UserPreferenceRecord? {
        val file = localFile("efis_local_prefs.json") ?: return null
        if (!file.exists()) return null
        return runCatching {
            val o = JSONObject(file.readText())
            UserPreferenceRecord(
                id = "default",
                userId = o.optString("userId"),
                darkTheme = o.optBoolean("darkTheme", true),
                preferredRegion = o.optString("preferredRegion", "ALL"),
                defaultModelEngine = o.optString("defaultModelEngine", "ENSEMBLE"),
                monteCarloIterations = o.optLong("monteCarloIterations", 5000L)
            )
        }.getOrNull()
    }

    private fun saveLocalPrefs(record: UserPreferenceRecord) {
        val file = localFile("efis_local_prefs.json") ?: return
        val obj = JSONObject().apply {
            put("userId", record.userId)
            put("darkTheme", record.darkTheme)
            put("preferredRegion", record.preferredRegion)
            put("defaultModelEngine", record.defaultModelEngine)
            put("monteCarloIterations", record.monteCarloIterations)
        }
        file.writeText(obj.toString())
    }
}
