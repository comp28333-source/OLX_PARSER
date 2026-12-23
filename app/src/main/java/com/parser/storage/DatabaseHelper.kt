package com.parser.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.parser.model.FeedSort
import com.parser.model.Listing
import com.parser.model.LocationScope
import com.parser.model.LogEntry
import com.parser.model.PriceChangeEvent
import com.parser.model.ProfileStats
import com.parser.model.SearchProfile
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.roundToInt

class DatabaseHelper private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val _changesFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 32)
    val changesFlow: SharedFlow<Unit> = _changesFlow.asSharedFlow()

    init { setWriteAheadLoggingEnabled(true) }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE listings (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                external_id TEXT NOT NULL,
                profile_id TEXT NOT NULL,
                title TEXT NOT NULL,
                price INTEGER NOT NULL,
                currency TEXT NOT NULL,
                url TEXT NOT NULL,
                image_url TEXT NOT NULL,
                location_text TEXT NOT NULL,
                location_scope TEXT NOT NULL,
                seller_name TEXT NOT NULL,
                is_private INTEGER NOT NULL DEFAULT 1,
                description TEXT NOT NULL DEFAULT '',
                score INTEGER NOT NULL DEFAULT 0,
                median_price INTEGER,
                discount_percent INTEGER NOT NULL DEFAULT 0,
                matched_reasons TEXT NOT NULL DEFAULT '',
                is_ignored INTEGER NOT NULL DEFAULT 0,
                is_favorite INTEGER NOT NULL DEFAULT 0,
                is_notified INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                published_at INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL,
                UNIQUE(external_id, profile_id)
            )""".trimIndent())
        db.execSQL("CREATE INDEX idx_listings_profile ON listings(profile_id, score DESC, updated_at DESC)")
        db.execSQL("CREATE INDEX idx_listings_ext ON listings(external_id)")
        db.execSQL("""
            CREATE TABLE price_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                external_id TEXT NOT NULL,
                profile_id TEXT NOT NULL,
                price INTEGER NOT NULL,
                recorded_at INTEGER NOT NULL
            )""".trimIndent())
        db.execSQL("CREATE INDEX idx_ph_ext ON price_history(external_id, profile_id, recorded_at DESC)")
        db.execSQL("""
            CREATE TABLE logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                level TEXT NOT NULL,
                tag TEXT NOT NULL,
                message TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )""".trimIndent())
        db.execSQL("CREATE INDEX idx_logs_time ON logs(created_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { if (oldVersion < 2) { runCatching { db.execSQL("ALTER TABLE listings ADD COLUMN published_at INTEGER NOT NULL DEFAULT 0") }; db.execSQL("UPDATE listings SET published_at = created_at WHERE published_at = 0") } }

    fun calculateMedianPrice(profileId: String, minSamples: Int): Int? {
        val prices = mutableListOf<Int>()
        readableDatabase.rawQuery(
            "SELECT price FROM listings WHERE profile_id = ? AND is_ignored = 0 AND price > 10 ORDER BY price ASC",
            arrayOf(profileId)
        ).use { c -> while (c.moveToNext()) prices.add(c.getInt(0)) }
        if (prices.size < minSamples) return null
        val mid = prices.size / 2
        return if (prices.size % 2 == 1) prices[mid] else ((prices[mid - 1] + prices[mid]) / 2.0).roundToInt()
    }

    fun isIgnored(externalId: String, profileId: String): Boolean {
        readableDatabase.rawQuery(
            "SELECT is_ignored FROM listings WHERE external_id = ? AND profile_id = ? LIMIT 1",
            arrayOf(externalId, profileId)
        ).use { c -> return c.moveToFirst() && c.getInt(0) == 1 }
    }

    fun wasAlreadyNotified(externalId: String, profileId: String): Boolean {
        readableDatabase.rawQuery(
            "SELECT is_notified FROM listings WHERE external_id = ? AND profile_id = ? LIMIT 1",
            arrayOf(externalId, profileId)
        ).use { c -> return c.moveToFirst() && c.getInt(0) == 1 }
    }

    @Synchronized
    fun upsertListing(listing: Listing): Pair<Boolean, PriceChangeEvent?> {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        var existingPrice: Int? = null
        var existingIgnored = false
        var existingFav = false
        var existingNotified = false
        var existingCreatedAt = now
        var exists = false

        db.rawQuery(
            "SELECT price, is_ignored, is_favorite, is_notified, created_at FROM listings WHERE external_id = ? AND profile_id = ? LIMIT 1",
            arrayOf(listing.externalId, listing.profileId)
        ).use { c ->
            if (c.moveToFirst()) {
                exists = true; existingPrice = c.getInt(0); existingIgnored = c.getInt(1) == 1
                existingFav = c.getInt(2) == 1; existingNotified = c.getInt(3) == 1; existingCreatedAt = c.getLong(4)
            }
        }

        val cv = ContentValues().apply {
            put("external_id", listing.externalId); put("profile_id", listing.profileId)
            put("title", listing.title); put("price", listing.price); put("currency", listing.currency)
            put("url", listing.url); put("image_url", listing.imageUrl)
            put("location_text", listing.locationText); put("location_scope", listing.locationScope.name)
            put("seller_name", listing.sellerName); put("is_private", if (listing.isPrivate) 1 else 0)
            if (listing.description.isNotEmpty()) put("description", listing.description)
            put("score", listing.score)
            if (listing.medianPrice != null) put("median_price", listing.medianPrice) else putNull("median_price")
            put("discount_percent", listing.discountPercent)
            put("matched_reasons", listing.matchedReasons.joinToString("\n"))
            put("is_ignored", if (existingIgnored || listing.isIgnored) 1 else 0)
            put("is_favorite", if (existingFav || listing.isFavorite) 1 else 0)
            put("is_notified", if (existingNotified || listing.isNotified) 1 else 0)
            put("published_at", listing.publishedAt); put("created_at", if (exists) existingCreatedAt else now); put("updated_at", now)
        }

        var priceChange: PriceChangeEvent? = null
        db.beginTransaction()
        try {
            if (!exists) {
                db.insertWithOnConflict("listings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                insertPriceHistory(db, listing.externalId, listing.profileId, listing.price, now)
            } else {
                db.update("listings", cv, "external_id = ? AND profile_id = ?", arrayOf(listing.externalId, listing.profileId))
                val oldP = existingPrice ?: listing.price
                if (listing.price > 0 && oldP > 0 && listing.price != oldP) {
                    insertPriceHistory(db, listing.externalId, listing.profileId, listing.price, now)
                    if (listing.price < oldP) {
                        val dropPct = (((oldP - listing.price).toDouble() / oldP) * 100.0).roundToInt()
                        priceChange = PriceChangeEvent(listing.externalId, oldP, listing.price, dropPct)
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        _changesFlow.tryEmit(Unit)
        return Pair(!exists, priceChange)
    }

    private fun insertPriceHistory(db: SQLiteDatabase, extId: String, profileId: String, price: Int, ts: Long) {
        val pv = ContentValues().apply {
            put("external_id", extId); put("profile_id", profileId); put("price", price); put("recorded_at", ts)
        }
        db.insert("price_history", null, pv)
    }

    fun markNotified(externalId: String, profileId: String) {
        val cv = ContentValues().apply { put("is_notified", 1) }
        writableDatabase.update("listings", cv, "external_id = ? AND profile_id = ?", arrayOf(externalId, profileId))
        _changesFlow.tryEmit(Unit)
    }

    fun setIgnored(externalId: String, ignored: Boolean) {
        val cv = ContentValues().apply { put("is_ignored", if (ignored) 1 else 0) }
        writableDatabase.update("listings", cv, "external_id = ?", arrayOf(externalId))
        _changesFlow.tryEmit(Unit)
    }

    fun setFavorite(externalId: String, profileId: String, favorite: Boolean) {
        val cv = ContentValues().apply { put("is_favorite", if (favorite) 1 else 0) }
        writableDatabase.update("listings", cv, "external_id = ? AND profile_id = ?", arrayOf(externalId, profileId))
        _changesFlow.tryEmit(Unit)
    }

    fun deleteProfileListings(profileId: String, keepFavorites: Boolean = true) {
        if (keepFavorites) writableDatabase.delete("listings", "profile_id = ? AND is_favorite = 0", arrayOf(profileId))
        else { writableDatabase.delete("listings", "profile_id = ?", arrayOf(profileId)); writableDatabase.delete("price_history", "profile_id = ?", arrayOf(profileId)) }
        _changesFlow.tryEmit(Unit)
    }

    fun getListings(
        profileId: String? = null, activeProfileIds: List<String> = emptyList(),
        scope: LocationScope? = null, onlyFavorites: Boolean = false,
        includeIgnored: Boolean = false, minScore: Int? = null,
        sort: FeedSort = FeedSort.NEWEST, limit: Int = 200
    ): List<Listing> {
        if (profileId == null && activeProfileIds.isEmpty()) return emptyList()
        val where = mutableListOf<String>(); val args = mutableListOf<String>()
        if (!includeIgnored) where.add("is_ignored = 0")
        if (onlyFavorites) where.add("is_favorite = 1")
        if (!profileId.isNullOrBlank()) { where.add("profile_id = ?"); args.add(profileId) }
        else { where.add("profile_id IN (${activeProfileIds.joinToString(",") { "?" }})"); args.addAll(activeProfileIds) }
        if (scope != null) { where.add("location_scope = ?"); args.add(scope.name) }
        if (minScore != null) { where.add("score >= ?"); args.add(minScore.toString()) }
        val wSql = if (where.isEmpty()) "" else "WHERE ${where.joinToString(" AND ")}"
        val orderSql = when (sort) {
            FeedSort.NEWEST -> "ORDER BY published_at DESC, id DESC"
            FeedSort.CHEAPEST -> "ORDER BY price ASC, published_at DESC"
            FeedSort.BEST_SCORE -> "ORDER BY score DESC, published_at DESC"
        }
        val sql = "SELECT id, external_id, profile_id, title, price, currency, url, image_url, location_text, location_scope, seller_name, is_private, score, median_price, discount_percent, matched_reasons, is_ignored, is_favorite, is_notified, created_at, updated_at, published_at FROM listings $wSql $orderSql LIMIT ?"
        args.add(limit.toString())
        val res = mutableListOf<Listing>()
        readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                val r = c.getString(15) ?: ""
                res.add(Listing(
                    id = c.getLong(0), externalId = c.getString(1), profileId = c.getString(2),
                    title = c.getString(3), price = c.getInt(4), currency = c.getString(5),
                    url = c.getString(6), imageUrl = c.getString(7), locationText = c.getString(8),
                    locationScope = runCatching { LocationScope.valueOf(c.getString(9)) }.getOrDefault(LocationScope.UKRAINE),
                    sellerName = c.getString(10), isPrivate = c.getInt(11) == 1, score = c.getInt(12),
                    medianPrice = if (c.isNull(13)) null else c.getInt(13), discountPercent = c.getInt(14),
                    matchedReasons = r.split("\n").filter { it.isNotBlank() },
                    isIgnored = c.getInt(16) == 1, isFavorite = c.getInt(17) == 1,
                    isNotified = c.getInt(18) == 1, createdAt = c.getLong(19), updatedAt = c.getLong(20), publishedAt = c.getLong(21)
                ))
            }
        }
        return res
    }

    fun getPriceHistory(externalId: String, profileId: String): List<Pair<Int, Long>> {
        val list = mutableListOf<Pair<Int, Long>>()
        readableDatabase.rawQuery(
            "SELECT price, recorded_at FROM price_history WHERE external_id = ? AND profile_id = ? ORDER BY recorded_at DESC LIMIT 20",
            arrayOf(externalId, profileId)
        ).use { c -> while (c.moveToNext()) list.add(c.getInt(0) to c.getLong(1)) }
        return list
    }

    fun getProfileStats(profiles: List<SearchProfile>, minScoreNotify: Int): List<ProfileStats> = profiles.map { p ->
        var total = 0; var local = 0; var ukraine = 0; var deals = 0; var lastUpd: Long? = null
        readableDatabase.rawQuery(
            """SELECT COUNT(*), SUM(CASE WHEN location_scope='LOCAL' THEN 1 ELSE 0 END),
               SUM(CASE WHEN location_scope='UKRAINE' THEN 1 ELSE 0 END),
               SUM(CASE WHEN score >= ? THEN 1 ELSE 0 END), MAX(updated_at)
               FROM listings WHERE profile_id = ? AND is_ignored = 0""",
            arrayOf(minScoreNotify.toString(), p.id)
        ).use { c ->
            if (c.moveToFirst()) {
                total = c.getInt(0); local = c.getInt(1); ukraine = c.getInt(2)
                deals = c.getInt(3); if (!c.isNull(4)) lastUpd = c.getLong(4)
            }
        }
        ProfileStats(p.id, p.name, total, local, ukraine, deals,
            calculateMedianPrice(p.id, p.marketBaseline.minSamples), lastUpd)
    }

    @Synchronized
    fun addLog(level: String, tag: String, message: String) {
        val cv = ContentValues().apply {
            put("level", level); put("tag", tag); put("message", message); put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insert("logs", null, cv)
        writableDatabase.execSQL("DELETE FROM logs WHERE id NOT IN (SELECT id FROM logs ORDER BY id DESC LIMIT 400)")
        _changesFlow.tryEmit(Unit)
    }

    fun getLogs(limit: Int = 150): List<LogEntry> {
        val res = mutableListOf<LogEntry>()
        readableDatabase.rawQuery("SELECT id, level, tag, message, created_at FROM logs ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) res.add(LogEntry(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)))
        }
        return res
    }

    fun clearLogs() { writableDatabase.delete("logs", null, null); _changesFlow.tryEmit(Unit) }

    fun clearOldListings(days: Int = 30): Int {
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        val d = writableDatabase.delete("listings", "updated_at < ? AND is_favorite = 0", arrayOf(cutoff.toString()))
        _changesFlow.tryEmit(Unit); return d
    }

    companion object {
        private const val DB_NAME = "olx_parser.db"
        private const val DB_VERSION = 2
        @Volatile private var instance: DatabaseHelper? = null
        fun getInstance(context: Context): DatabaseHelper =
            instance ?: synchronized(this) { instance ?: DatabaseHelper(context).also { instance = it } }
    }
}
