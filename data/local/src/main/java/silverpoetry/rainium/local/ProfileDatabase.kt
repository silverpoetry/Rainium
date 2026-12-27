package silverpoetry.rainium.local

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import java.io.File

/**
 * User data has no network replica. A failed open must preserve the database and
 * its journal. The platform default corruption handler can delete both.
 */
internal abstract class ProfileDatabase(context: Context, path: File) : SQLiteOpenHelper(
    context.applicationContext, path.absolutePath, null, VERSION,
    DatabaseErrorHandler { Log.e("ShellStorage", "Profile database unreadable. Original retained.") },
) {
    final override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw SQLiteException("Unsupported older profile schema")
    }

    final override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw SQLiteException("Profile needs a newer browser")
    }

    private companion object {
        const val VERSION = 1
    }
}
