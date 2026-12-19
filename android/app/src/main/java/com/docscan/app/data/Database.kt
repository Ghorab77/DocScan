package com.docscan.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Look applied when a page is rendered. The captured photo itself is never changed. */
enum class ScanFilter { ORIGINAL, MAGIC, GRAY, BW }

/** Built-in tags shown as library chips; users can add their own too. */
object Tags {
    const val RECEIPTS = "receipts"
    const val IDS = "ids"
    const val BOOKS = "books"
    const val CONTRACTS = "contracts"
    val builtIn = listOf(RECEIPTS, IDS, BOOKS, CONTRACTS)
    fun parse(s: String): List<String> = s.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    fun join(list: List<String>): String = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
}

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val tags: String = "",          // newline separated
    val folder: String = "",        // "" = not in a folder
) {
    val tagList: List<String> get() = Tags.parse(tags)
}

@Entity(
    tableName = "pages",
    foreignKeys = [ForeignKey(
        entity = DocumentEntity::class,
        parentColumns = ["id"],
        childColumns = ["documentId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("documentId")],
)
data class PageEntity(
    @PrimaryKey val id: String,
    val documentId: Long,
    val position: Int,
    val filter: String = ScanFilter.MAGIC.name,
    val rotation: Int = 0,          // quarter turns clockwise
    val ocrText: String = "",
    val ocrJson: String? = null,    // null = not read yet
    val version: Int = 0,           // bumped when the rendered image changes
    val quad: String? = null,       // crop corners on the source photo (JSON), null = whole photo
    val markup: String? = null,     // redactions and signatures (JSON), on the final page
    val brightness: Int = 0,        // -100..100, applied after the filter
    val contrast: Int = 0,          // -100..100, applied after the filter
    val cleanup: String? = null,    // clean-up fixes allowed on this page ("fingers,edges,moire" or "none"), null = not chosen yet
    val soft: Boolean = false,      // the photo was soft (blurry) when taken: Magic and Black-and-white sharpen harder
) {
    val scanFilter: ScanFilter get() = runCatching { ScanFilter.valueOf(filter) }.getOrDefault(ScanFilter.ORIGINAL)
}

data class DocumentWithPages(
    @Embedded val document: DocumentEntity,
    @Relation(parentColumn = "id", entityColumn = "documentId")
    val pages: List<PageEntity>,
) {
    val orderedPages: List<PageEntity> get() = pages.sortedBy { it.position }
    val allText: String
        get() = orderedPages.map { it.ocrText }.filter { it.isNotBlank() }.joinToString("\n\n")
}

@Dao
interface DocDao {
    @Transaction
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    fun observeDocuments(): Flow<List<DocumentWithPages>>

    @Transaction
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    suspend fun allDocuments(): List<DocumentWithPages>

    @Transaction
    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun document(id: Long): DocumentWithPages?

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun page(id: String): PageEntity?

    /** Every page id in the database (the folder names that must be kept). */
    @Query("SELECT id FROM pages")
    suspend fun pageIds(): List<String>

    @Insert suspend fun insertDocument(doc: DocumentEntity): Long
    @Update suspend fun updateDocument(doc: DocumentEntity)
    @Query("DELETE FROM documents WHERE id = :id") suspend fun deleteDocument(id: Long)

    @Insert suspend fun insertPages(pages: List<PageEntity>)
    @Update suspend fun updatePage(page: PageEntity)
    /** Text only, so an edit made while the page was being read (filter, crop, rotate) is kept. */
    @Query("UPDATE pages SET ocrText = :text, ocrJson = :json WHERE id = :id")
    suspend fun setPageText(id: String, text: String, json: String?)
    @Query("UPDATE documents SET folder = :target WHERE folder = :source")
    suspend fun moveFolder(source: String, target: String)
    /** Text read from render [version]; 0 rows when the page was redrawn meanwhile (a redaction, crop or turn). */
    @Query("UPDATE pages SET ocrText = :text, ocrJson = :json WHERE id = :id AND version = :version")
    suspend fun setPageTextAt(id: String, text: String, json: String?, version: Int): Int
    /**
     * Turn set by the automatic upright step: only while the page is still as it was read (never
     * turned, same version), so a turn or edit the user made meanwhile always wins. Returns the
     * rows changed (0 when the page moved on).
     */
    @Query("UPDATE pages SET rotation = :rotation, markup = :markup, version = version + 1 WHERE id = :id AND rotation = 0 AND version = :version")
    suspend fun setAutoRotation(id: String, rotation: Int, markup: String?, version: Int): Int
    @Query("UPDATE documents SET tags = :tags WHERE id = :id")
    suspend fun setDocumentTags(id: Long, tags: String)
    @Update suspend fun updatePages(pages: List<PageEntity>)
    /** Where a page sits (document and order) and nothing else, so text read meanwhile is kept. */
    @Query("UPDATE pages SET documentId = :docId, position = :position WHERE id = :id")
    suspend fun setPlace(id: String, docId: Long, position: Int)
    @Query("DELETE FROM pages WHERE id = :id") suspend fun deletePage(id: String)

    @Query("UPDATE documents SET updatedAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long = System.currentTimeMillis())
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE documents ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE pages ADD COLUMN quad TEXT")
        db.execSQL("ALTER TABLE pages ADD COLUMN markup TEXT")
    }
}

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pages ADD COLUMN brightness INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE pages ADD COLUMN contrast INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE documents ADD COLUMN folder TEXT NOT NULL DEFAULT ''")
    }
}

private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pages ADD COLUMN cleanup TEXT")
    }
}

/** Step 16: pages taken soft (the blur check at capture) are sharpened harder. Old pages were not soft. */
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pages ADD COLUMN soft INTEGER NOT NULL DEFAULT 0")
    }
}

/** Every migration, oldest first (also used by the migration test). */
internal val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

@Database(entities = [DocumentEntity::class, PageEntity::class], version = 5, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): DocDao

    companion object {
        @Volatile private var instance: AppDatabase? = null
        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "docscan.db")
                .addMigrations(*ALL_MIGRATIONS)
                .build().also { instance = it }
        }
    }
}
