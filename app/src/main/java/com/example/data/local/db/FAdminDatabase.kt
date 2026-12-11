package com.example.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.db.dao.ContentManagementDao
import com.example.data.local.db.dao.CurriculumDao
import com.example.data.local.db.dao.LearnerProgressDao
import com.example.data.local.db.entity.AnswerOptionEntity
import com.example.data.local.db.entity.AssessmentAttemptEntity
import com.example.data.local.db.entity.AssessmentEntity
import com.example.data.local.db.entity.ChapterEntity
import com.example.data.local.db.entity.ChapterProgressEntity
import com.example.data.local.db.entity.ContentImportHistoryEntity
import com.example.data.local.db.entity.ContentPackageEntity
import com.example.data.local.db.entity.ContentVersionEntity
import com.example.data.local.db.entity.CourseEntity
import com.example.data.local.db.entity.CourseLevelEntity
import com.example.data.local.db.entity.DailyLearningPlanEntity
import com.example.data.local.db.entity.LearningObjectiveEntity
import com.example.data.local.db.entity.LessonBookmarkEntity
import com.example.data.local.db.entity.LessonContentEntity
import com.example.data.local.db.entity.LessonEntity
import com.example.data.local.db.entity.LessonNoteEntity
import com.example.data.local.db.entity.LessonProgressEntity
import com.example.data.local.db.entity.LevelProgressEntity
import com.example.data.local.db.entity.LocalLearnerConfigEntity
import com.example.data.local.db.entity.ModuleEntity
import com.example.data.local.db.entity.ModuleProgressEntity
import com.example.data.local.db.entity.PracticalExerciseEntity
import com.example.data.local.db.entity.QuestionEntity
import com.example.data.local.db.entity.ReminderEntity

@Database(
  entities = [
    ContentPackageEntity::class,
    ContentVersionEntity::class,
    ContentImportHistoryEntity::class,
    CourseEntity::class,
    CourseLevelEntity::class,
    ModuleEntity::class,
    ChapterEntity::class,
    LessonEntity::class,
    LearningObjectiveEntity::class,
    LessonContentEntity::class,
    PracticalExerciseEntity::class,
    AssessmentEntity::class,
    QuestionEntity::class,
    AnswerOptionEntity::class,
    AssessmentAttemptEntity::class,
    LessonProgressEntity::class,
    LessonBookmarkEntity::class,
    LessonNoteEntity::class,
    ChapterProgressEntity::class,
    ModuleProgressEntity::class,
    LevelProgressEntity::class,
    DailyLearningPlanEntity::class,
    ReminderEntity::class,
    LocalLearnerConfigEntity::class,
  ],
  version = FAdminDatabase.SCHEMA_VERSION,
  exportSchema = true,
)
abstract class FAdminDatabase : RoomDatabase() {
  abstract fun curriculumDao(): CurriculumDao
  abstract fun learnerProgressDao(): LearnerProgressDao
  abstract fun contentManagementDao(): ContentManagementDao

  companion object {
    const val DATABASE_NAME = "f_admin_learning.db"
    const val SCHEMA_VERSION = 4

    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE course_levels ADD COLUMN description_fa TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE course_levels ADD COLUMN is_active INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE modules ADD COLUMN summary_fa TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE modules ADD COLUMN is_active INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE chapters ADD COLUMN summary_fa TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE chapters ADD COLUMN is_active INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE lessons ADD COLUMN summary TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE lessons ADD COLUMN summary_fa TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE lessons ADD COLUMN is_active INTEGER NOT NULL DEFAULT 1")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_learning_objectives_sort_order ON learning_objectives (sort_order)")
      }
    }

    /**
     * Safe, non-destructive consolidation migration from multi-profile v2 to single-local-learner v3:
     * - Preserves all curriculum packages, courses, levels, modules, chapters, lessons, objectives, and assessments.
     * - Preserves most recently active learner settings (daily_target_minutes, current_level_id, preferred_language)
     *   in [local_learner_config].
     * - Consolidates [user_lesson_progress] into [lesson_progress] conservatively so incomplete or review-required
     *   work and invalid completed records (missing/non-positive completed_at) are NEVER marked completed.
     * - Reconciles chapter, module, and level progress without inflating incomplete summaries to 100%.
     * - Preserves ALL [assessment_attempts] without collapsing identical scores.
     * - Consolidates [daily_learning_plans] by date_epoch_day summing completed study minutes/lessons.
     * - Consolidates [reminders] while deduplicating identical (title, hour, minute, days_mask) schedules.
     * - Drops obsolete multi-user tables and foreign keys cleanly.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        // 1. Preserve local learner config from most recently active profile (if any)
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS local_learner_config (
            id INTEGER NOT NULL PRIMARY KEY,
            daily_target_minutes INTEGER NOT NULL,
            current_level_id TEXT,
            preferred_language TEXT NOT NULL,
            updated_at INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT OR IGNORE INTO local_learner_config (
            id,
            daily_target_minutes,
            current_level_id,
            preferred_language,
            updated_at
          )
          SELECT
            1,
            daily_target_minutes,
            current_level_id,
            preferred_language,
            updated_at
          FROM user_profiles
          ORDER BY last_active_at DESC, user_id ASC
          LIMIT 1
          """.trimIndent()
        )

        // 2. Consolidate lesson progress deterministically & conservatively
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS lesson_progress (
            lesson_id TEXT NOT NULL PRIMARY KEY,
            status TEXT NOT NULL,
            completion_percent INTEGER NOT NULL,
            time_spent_seconds INTEGER NOT NULL,
            last_accessed_at INTEGER NOT NULL,
            completed_at INTEGER,
            FOREIGN KEY(lesson_id) REFERENCES lessons(lesson_id) ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO lesson_progress (
            lesson_id,
            status,
            completion_percent,
            time_spent_seconds,
            last_accessed_at,
            completed_at
          )
          SELECT
            ulp.lesson_id,
            CASE
              WHEN MAX(CASE WHEN LOWER(TRIM(ulp.status)) = 'review_required' THEN 1 ELSE 0 END) = 1
                THEN 'review_required'
              WHEN MAX(
                CASE
                  WHEN LOWER(TRIM(ulp.status)) = 'in_progress' THEN 1
                  WHEN LOWER(TRIM(ulp.status)) = 'completed'
                    AND (ulp.completed_at IS NULL OR ulp.completed_at <= 0) THEN 1
                  WHEN LOWER(TRIM(ulp.status)) NOT IN ('completed', 'review_required', 'available', 'locked')
                    AND (ulp.completion_percent BETWEEN 1 AND 99 OR ulp.time_spent_seconds > 0) THEN 1
                  ELSE 0
                END
              ) = 1
                THEN 'in_progress'
              WHEN MAX(
                CASE
                  WHEN LOWER(TRIM(ulp.status)) = 'completed'
                    AND ulp.completed_at IS NOT NULL
                    AND ulp.completed_at > 0 THEN 1
                  ELSE 0
                END
              ) = 1
                THEN 'completed'
              WHEN MAX(CASE WHEN LOWER(TRIM(ulp.status)) = 'available' THEN 1 ELSE 0 END) = 1
                THEN 'available'
              WHEN MAX(CASE WHEN LOWER(TRIM(ulp.status)) = 'locked' THEN 1 ELSE 0 END) = 1
                THEN 'locked'
              ELSE 'not_started'
            END AS consolidated_status,
            CASE
              WHEN MAX(CASE WHEN LOWER(TRIM(ulp.status)) = 'review_required' THEN 1 ELSE 0 END) = 1
                OR MAX(
                  CASE
                    WHEN LOWER(TRIM(ulp.status)) = 'in_progress' THEN 1
                    WHEN LOWER(TRIM(ulp.status)) = 'completed'
                      AND (ulp.completed_at IS NULL OR ulp.completed_at <= 0) THEN 1
                    WHEN LOWER(TRIM(ulp.status)) NOT IN ('completed', 'review_required', 'available', 'locked')
                      AND (ulp.completion_percent BETWEEN 1 AND 99 OR ulp.time_spent_seconds > 0) THEN 1
                    ELSE 0
                  END
                ) = 1
                THEN MIN(
                  99,
                  MAX(
                    CASE
                      WHEN LOWER(TRIM(ulp.status)) = 'completed'
                        AND ulp.completed_at IS NOT NULL
                        AND ulp.completed_at > 0 THEN 0
                      ELSE MIN(99, MAX(0, ulp.completion_percent))
                    END
                  )
                )
              WHEN MAX(
                CASE
                  WHEN LOWER(TRIM(ulp.status)) = 'completed'
                    AND ulp.completed_at IS NOT NULL
                    AND ulp.completed_at > 0 THEN 1
                  ELSE 0
                END
              ) = 1
                THEN 100
              ELSE 0
            END AS consolidated_percent,
            SUM(MAX(0, ulp.time_spent_seconds)) AS consolidated_time_spent,
            MAX(ulp.last_accessed_at) AS consolidated_last_accessed,
            CASE
              WHEN MAX(CASE WHEN LOWER(TRIM(ulp.status)) = 'review_required' THEN 1 ELSE 0 END) = 1
                OR MAX(
                  CASE
                    WHEN LOWER(TRIM(ulp.status)) = 'in_progress' THEN 1
                    WHEN LOWER(TRIM(ulp.status)) = 'completed'
                      AND (ulp.completed_at IS NULL OR ulp.completed_at <= 0) THEN 1
                    WHEN LOWER(TRIM(ulp.status)) NOT IN ('completed', 'review_required', 'available', 'locked')
                      AND (ulp.completion_percent BETWEEN 1 AND 99 OR ulp.time_spent_seconds > 0) THEN 1
                    ELSE 0
                  END
                ) = 1
                THEN NULL
              ELSE MAX(
                CASE
                  WHEN LOWER(TRIM(ulp.status)) = 'completed'
                    AND ulp.completed_at IS NOT NULL
                    AND ulp.completed_at > 0 THEN ulp.completed_at
                  ELSE NULL
                END
              )
            END AS consolidated_completed_at
          FROM user_lesson_progress ulp
          WHERE EXISTS (SELECT 1 FROM lessons l WHERE l.lesson_id = ulp.lesson_id)
          GROUP BY ulp.lesson_id
          """.trimIndent()
        )
        db.execSQL("DROP TABLE IF EXISTS user_lesson_progress")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_lesson_progress_last_accessed_at ON lesson_progress (last_accessed_at)")

        // 3. Reconcile chapter progress conservatively
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS chapter_progress (
            chapter_id TEXT NOT NULL PRIMARY KEY,
            completed_lessons INTEGER NOT NULL,
            total_lessons INTEGER NOT NULL,
            completion_percent INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            FOREIGN KEY(chapter_id) REFERENCES chapters(chapter_id) ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO chapter_progress (
            chapter_id,
            completed_lessons,
            total_lessons,
            completion_percent,
            updated_at
          )
          SELECT
            ucp.chapter_id,
            CASE
              WHEN MIN(ucp.completion_percent) < 100 AND MAX(ucp.completion_percent) = 100
                THEN MIN(ucp.completed_lessons)
              ELSE MAX(ucp.completed_lessons)
            END,
            MAX(ucp.total_lessons),
            CASE
              WHEN MIN(ucp.completion_percent) < 100 AND MAX(ucp.completion_percent) = 100
                THEN MIN(ucp.completion_percent)
              ELSE MAX(ucp.completion_percent)
            END,
            MAX(ucp.updated_at)
          FROM user_chapter_progress ucp
          WHERE EXISTS (SELECT 1 FROM chapters ch WHERE ch.chapter_id = ucp.chapter_id)
          GROUP BY ucp.chapter_id
          """.trimIndent()
        )
        db.execSQL("DROP TABLE IF EXISTS user_chapter_progress")

        // 4. Reconcile module progress conservatively
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS module_progress (
            module_id TEXT NOT NULL PRIMARY KEY,
            completion_percent INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            FOREIGN KEY(module_id) REFERENCES modules(module_id) ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO module_progress (module_id, completion_percent, updated_at)
          SELECT
            ump.module_id,
            CASE
              WHEN MIN(ump.completion_percent) < 100 AND MAX(ump.completion_percent) = 100
                THEN MIN(ump.completion_percent)
              ELSE MAX(ump.completion_percent)
            END,
            MAX(ump.updated_at)
          FROM user_module_progress ump
          WHERE EXISTS (SELECT 1 FROM modules m WHERE m.module_id = ump.module_id)
          GROUP BY ump.module_id
          """.trimIndent()
        )
        db.execSQL("DROP TABLE IF EXISTS user_module_progress")

        // 5. Reconcile level progress conservatively
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS level_progress (
            level_id TEXT NOT NULL PRIMARY KEY,
            is_unlocked INTEGER NOT NULL,
            completion_percent INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            FOREIGN KEY(level_id) REFERENCES course_levels(level_id) ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO level_progress (level_id, is_unlocked, completion_percent, updated_at)
          SELECT
            ulp.level_id,
            MAX(ulp.is_unlocked),
            CASE
              WHEN MIN(ulp.completion_percent) < 100 AND MAX(ulp.completion_percent) = 100
                THEN MIN(ulp.completion_percent)
              ELSE MAX(ulp.completion_percent)
            END,
            MAX(ulp.updated_at)
          FROM user_level_progress ulp
          WHERE EXISTS (SELECT 1 FROM course_levels cl WHERE cl.level_id = ulp.level_id)
          GROUP BY ulp.level_id
          """.trimIndent()
        )
        db.execSQL("DROP TABLE IF EXISTS user_level_progress")

        // 6. Preserve ALL assessment attempts (including identical scores) without user_id
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS assessment_attempts_v3 (
            attempt_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            assessment_id TEXT NOT NULL,
            score_percent INTEGER NOT NULL,
            correct_count INTEGER NOT NULL,
            total_questions INTEGER NOT NULL,
            passed INTEGER NOT NULL,
            started_at INTEGER NOT NULL,
            completed_at INTEGER NOT NULL,
            FOREIGN KEY(assessment_id) REFERENCES assessments(assessment_id) ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO assessment_attempts_v3 (
            attempt_id,
            assessment_id,
            score_percent,
            correct_count,
            total_questions,
            passed,
            started_at,
            completed_at
          )
          SELECT
            attempt_id,
            assessment_id,
            score_percent,
            correct_count,
            total_questions,
            passed,
            started_at,
            completed_at
          FROM assessment_attempts
          WHERE EXISTS (SELECT 1 FROM assessments a WHERE a.assessment_id = assessment_attempts.assessment_id)
          """.trimIndent()
        )
        db.execSQL("DROP TABLE IF EXISTS assessment_attempts")
        db.execSQL("ALTER TABLE assessment_attempts_v3 RENAME TO assessment_attempts")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_assessment_attempts_assessment_id ON assessment_attempts (assessment_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_assessment_attempts_completed_at ON assessment_attempts (completed_at)")

        // 7. Consolidate daily learning plans per calendar day
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS daily_learning_plans_v3 (
            plan_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            date_epoch_day INTEGER NOT NULL,
            target_minutes INTEGER NOT NULL,
            completed_minutes INTEGER NOT NULL,
            target_lessons INTEGER NOT NULL,
            completed_lessons INTEGER NOT NULL,
            streak_days INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO daily_learning_plans_v3 (
            plan_id,
            date_epoch_day,
            target_minutes,
            completed_minutes,
            target_lessons,
            completed_lessons,
            streak_days,
            updated_at
          )
          SELECT
            MIN(plan_id),
            date_epoch_day,
            MAX(target_minutes),
            SUM(MAX(0, completed_minutes)),
            MAX(target_lessons),
            SUM(MAX(0, completed_lessons)),
            MAX(streak_days),
            MAX(updated_at)
          FROM daily_learning_plans
          GROUP BY date_epoch_day
          """.trimIndent()
        )
        db.execSQL("DROP TABLE IF EXISTS daily_learning_plans")
        db.execSQL("ALTER TABLE daily_learning_plans_v3 RENAME TO daily_learning_plans")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_daily_learning_plans_date_epoch_day ON daily_learning_plans (date_epoch_day)")

        // 8. Consolidate reminders and deduplicate identical schedules
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS reminders_v3 (
            reminder_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            title TEXT NOT NULL,
            hour_of_day INTEGER NOT NULL,
            minute_of_hour INTEGER NOT NULL,
            days_mask INTEGER NOT NULL,
            is_enabled INTEGER NOT NULL,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO reminders_v3 (
            reminder_id,
            title,
            hour_of_day,
            minute_of_hour,
            days_mask,
            is_enabled,
            created_at,
            updated_at
          )
          SELECT
            MIN(reminder_id),
            TRIM(title),
            hour_of_day,
            minute_of_hour,
            days_mask,
            MAX(is_enabled),
            MIN(created_at),
            MAX(updated_at)
          FROM reminders
          GROUP BY LOWER(TRIM(title)), hour_of_day, minute_of_hour, days_mask
          """.trimIndent()
        )
        db.execSQL("DROP TABLE IF EXISTS reminders")
        db.execSQL("ALTER TABLE reminders_v3 RENAME TO reminders")

        // 9. Remove obsolete user_profiles table
        db.execSQL("DROP TABLE IF EXISTS user_profiles")
      }
    }

    /**
     * Non-destructive v3 -> v4 migration for Phase 02 Prompt 02 Lesson Reader:
     * - Adds reading position & end-reached tracking columns to [lesson_progress].
     * - Creates local-only [lesson_bookmarks] and [lesson_notes] tables linked via lesson_id.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE lesson_progress ADD COLUMN last_read_block_index INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE lesson_progress ADD COLUMN last_read_content_id TEXT")
        db.execSQL("ALTER TABLE lesson_progress ADD COLUMN last_scroll_offset INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE lesson_progress ADD COLUMN reached_end INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE lesson_progress ADD COLUMN completed_exercises_json TEXT NOT NULL DEFAULT '[]'")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS lesson_bookmarks (
            lesson_id TEXT NOT NULL PRIMARY KEY,
            created_at INTEGER NOT NULL,
            FOREIGN KEY(lesson_id) REFERENCES lessons(lesson_id) ON DELETE CASCADE
          )
          """.trimIndent()
        )

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS lesson_notes (
            note_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            lesson_id TEXT NOT NULL,
            note_text TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            FOREIGN KEY(lesson_id) REFERENCES lessons(lesson_id) ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_lesson_notes_lesson_id ON lesson_notes (lesson_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_lesson_notes_updated_at ON lesson_notes (updated_at)")
      }
    }

    /**
     * Explicit, non-destructive migration registry for F ADMIN schema evolutions.
     * Never use fallbackToDestructiveMigration() in production builds.
     */
    val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)

    @Volatile
    private var INSTANCE: FAdminDatabase? = null

    fun getInstance(context: Context): FAdminDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          FAdminDatabase::class.java,
          DATABASE_NAME,
        )
          .addCallback(
            object : Callback() {
              override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                db.execSQL("PRAGMA foreign_keys=ON;")
              }
            }
          )
          .addMigrations(*MIGRATIONS)
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
