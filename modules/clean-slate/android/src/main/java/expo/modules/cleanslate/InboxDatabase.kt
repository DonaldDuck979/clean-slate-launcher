package expo.modules.cleanslate

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** On-device store for conversations and the Quiet Digest. Nothing here leaves the phone. */
internal class InboxDatabase private constructor(context: Context) :
  SQLiteOpenHelper(context, "inbox.db", null, 1) {

  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE contacts (key TEXT PRIMARY KEY, name TEXT NOT NULL)")
    db.execSQL(
      """CREATE TABLE messages (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        contact_key TEXT NOT NULL,
        app TEXT NOT NULL,
        sender TEXT NOT NULL,
        body TEXT NOT NULL,
        outgoing INTEGER NOT NULL,
        timestamp INTEGER NOT NULL,
        read INTEGER NOT NULL,
        UNIQUE (contact_key, app, sender, body, timestamp))"""
    )
    db.execSQL("CREATE INDEX messages_by_contact ON messages (contact_key, timestamp)")
    db.execSQL(
      """CREATE TABLE handles (
        contact_key TEXT NOT NULL,
        app TEXT NOT NULL,
        handle TEXT NOT NULL,
        PRIMARY KEY (contact_key, app))"""
    )
    db.execSQL(
      """CREATE TABLE digest (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        app_label TEXT NOT NULL,
        title TEXT NOT NULL,
        body TEXT NOT NULL,
        timestamp INTEGER NOT NULL,
        UNIQUE (app_label, title, body))"""
    )
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

  data class Message(
    val app: String,
    val sender: String,
    val body: String,
    val outgoing: Boolean,
    val timestamp: Long,
    /** False when the source gave no reliable time, so a repost can carry a new one. */
    val exactTime: Boolean = true
  )

  /** Returns whether anything new was stored. */
  fun addMessages(contactName: String, messages: List<Message>): Boolean {
    val key = saveContact(contactName)
    var added = false
    val db = writableDatabase
    db.beginTransaction()
    try {
      for (incoming in messages) {
        val message = if (incoming.exactTime) {
          incoming
        } else {
          val body = MessageText.newPart(incoming.body, recentFrom(db, key, incoming.app)) ?: continue
          incoming.copy(body = body)
        }
        if (isRepost(db, key, message)) continue
        val row = ContentValues().apply {
          put("contact_key", key)
          put("app", message.app)
          put("sender", message.sender)
          put("body", message.body)
          put("outgoing", if (message.outgoing) 1 else 0)
          put("timestamp", message.timestamp)
          put("read", if (message.outgoing) 1 else 0)
        }
        val id = db.insertWithOnConflict("messages", null, row, SQLiteDatabase.CONFLICT_IGNORE)
        if (id != -1L) added = true
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
    return added
  }

  private fun recentFrom(db: SQLiteDatabase, key: String, app: String): List<String> = db.rawQuery(
    """SELECT body FROM messages WHERE contact_key = ? AND app = ? AND outgoing = 0
      ORDER BY timestamp DESC, id DESC LIMIT 20""",
    arrayOf(key, app)
  ).mapRows { it.getString(0) }.reversed()

  /**
   * Apps repost a notification to update it. A reply sent from here comes back in the app's own
   * notification with a slightly different time, so match those by text within a window.
   */
  private fun isRepost(db: SQLiteDatabase, key: String, message: Message): Boolean {
    val windowMs = when {
      message.outgoing -> 120_000L
      !message.exactTime -> 10_000L
      else -> return false
    }
    return db.rawQuery(
      """SELECT 1 FROM messages WHERE contact_key = ? AND app = ? AND body = ? AND outgoing = ?
        AND ABS(timestamp - ?) < ? LIMIT 1""",
      arrayOf(
        key, message.app, message.body, if (message.outgoing) "1" else "0",
        message.timestamp.toString(), windowMs.toString()
      )
    ).use { it.moveToFirst() }
  }

  fun saveContact(name: String): String {
    val key = ContactNames.key(name)
    require(key.isNotEmpty()) { "A person needs a name" }
    val row = ContentValues().apply {
      put("key", key)
      put("name", ContactNames.clean(name))
    }
    writableDatabase.insertWithOnConflict("contacts", null, row, SQLiteDatabase.CONFLICT_IGNORE)
    return key
  }

  fun threads(): List<Map<String, Any?>> = readableDatabase.rawQuery(
    """SELECT c.key, c.name, m.body, m.outgoing, m.timestamp,
        (SELECT GROUP_CONCAT(DISTINCT app) FROM (
          SELECT app FROM messages WHERE contact_key = c.key
          UNION SELECT app FROM handles WHERE contact_key = c.key)),
        EXISTS (SELECT 1 FROM messages WHERE contact_key = c.key AND read = 0)
      FROM contacts c LEFT JOIN messages m ON m.id =
        (SELECT id FROM messages WHERE contact_key = c.key ORDER BY timestamp DESC, id DESC LIMIT 1)
      ORDER BY m.timestamp IS NULL, m.timestamp DESC, c.name""",
    null
  ).mapRows {
    mapOf(
      "key" to it.getString(0),
      "name" to it.getString(1),
      "lastBody" to it.getString(2),
      "lastOutgoing" to (it.getInt(3) == 1),
      "timestamp" to if (it.isNull(4)) null else it.getLong(4).toDouble(),
      "apps" to (it.getString(5)?.split(",") ?: emptyList()),
      "unread" to (it.getInt(6) == 1)
    )
  }

  /** The most recent messages, oldest first. */
  fun messages(key: String): List<Map<String, Any?>> = readableDatabase.rawQuery(
    """SELECT id, app, sender, body, outgoing, timestamp FROM messages
      WHERE contact_key = ? ORDER BY timestamp DESC, id DESC LIMIT 300""",
    arrayOf(key)
  ).mapRows {
    mapOf(
      "id" to it.getInt(0),
      "app" to it.getString(1),
      "sender" to it.getString(2),
      "body" to it.getString(3),
      "outgoing" to (it.getInt(4) == 1),
      "timestamp" to it.getLong(5).toDouble()
    )
  }.reversed()

  fun markRead(key: String) {
    val row = ContentValues().apply { put("read", 1) }
    writableDatabase.update("messages", row, "contact_key = ? AND read = 0", arrayOf(key))
  }

  fun handles(key: String): Map<String, String> = readableDatabase.rawQuery(
    "SELECT app, handle FROM handles WHERE contact_key = ?", arrayOf(key)
  ).mapRows { it.getString(0) to it.getString(1) }.toMap()

  fun setHandle(key: String, app: String, handle: String, replace: Boolean = true) {
    if (handle.isBlank()) {
      writableDatabase.delete("handles", "contact_key = ? AND app = ?", arrayOf(key, app))
      return
    }
    val row = ContentValues().apply {
      put("contact_key", key)
      put("app", app)
      put("handle", handle.trim())
    }
    val onConflict = if (replace) SQLiteDatabase.CONFLICT_REPLACE else SQLiteDatabase.CONFLICT_IGNORE
    writableDatabase.insertWithOnConflict("handles", null, row, onConflict)
  }

  fun deleteContact(key: String) {
    val db = writableDatabase
    db.delete("messages", "contact_key = ?", arrayOf(key))
    db.delete("handles", "contact_key = ?", arrayOf(key))
    db.delete("contacts", "key = ?", arrayOf(key))
  }

  fun addDigest(appLabel: String, title: String, body: String, timestamp: Long) {
    val row = ContentValues().apply {
      put("app_label", appLabel)
      put("title", title)
      put("body", body)
      put("timestamp", timestamp)
    }
    writableDatabase.insertWithOnConflict("digest", null, row, SQLiteDatabase.CONFLICT_REPLACE)
  }

  fun digest(): List<Map<String, Any?>> = readableDatabase.rawQuery(
    "SELECT id, app_label, title, body, timestamp FROM digest ORDER BY timestamp DESC LIMIT 300", null
  ).mapRows {
    mapOf(
      "id" to it.getInt(0),
      "app" to it.getString(1),
      "title" to it.getString(2),
      "body" to it.getString(3),
      "timestamp" to it.getLong(4).toDouble()
    )
  }

  fun clearDigest() {
    writableDatabase.delete("digest", null, null)
  }

  private fun <T> Cursor.mapRows(row: (Cursor) -> T): List<T> = use {
    val out = ArrayList<T>(count)
    while (moveToNext()) out += row(this)
    out
  }

  companion object {
    @Volatile private var instance: InboxDatabase? = null

    fun get(context: Context): InboxDatabase = instance ?: synchronized(this) {
      instance ?: InboxDatabase(context.applicationContext).also { instance = it }
    }
  }
}
