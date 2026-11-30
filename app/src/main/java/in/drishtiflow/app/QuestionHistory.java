package in.drishtiflow.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.concurrent.TimeUnit;

final class QuestionHistory extends SQLiteOpenHelper {
    private static final long RETENTION_MS = TimeUnit.DAYS.toMillis(7);
    private static final String TABLE = "questions";

    QuestionHistory(Context context) {
        super(context, "question_history.db", null, 1);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        try (Cursor result = db.rawQuery("PRAGMA secure_delete = ON", null)) {
            result.moveToFirst();
        }
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE questions (id INTEGER PRIMARY KEY, question TEXT NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX questions_created_at ON questions (created_at)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int previous, int current) {
        throw new IllegalStateException("No migration for question history version " + previous);
    }

    void record(String question, long createdAt) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            deleteExpired(db, createdAt);
            ContentValues values = new ContentValues();
            values.put("question", question);
            values.put("created_at", createdAt);
            db.insertOrThrow(TABLE, null, values);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void removeExpired() {
        deleteExpired(getWritableDatabase(), System.currentTimeMillis());
    }

    private static void deleteExpired(SQLiteDatabase db, long now) {
        db.delete(TABLE, "created_at <= ?", new String[] { Long.toString(now - RETENTION_MS) });
    }

    void clearQuestions() {
        getWritableDatabase().delete(TABLE, null, null);
    }
}
