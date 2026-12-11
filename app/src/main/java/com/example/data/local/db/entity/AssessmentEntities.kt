package com.example.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "assessments",
  foreignKeys = [
    ForeignKey(
      entity = CourseEntity::class,
      parentColumns = ["course_id"],
      childColumns = ["course_id"],
      onDelete = ForeignKey.CASCADE,
    ),
    ForeignKey(
      entity = CourseLevelEntity::class,
      parentColumns = ["level_id"],
      childColumns = ["level_id"],
      onDelete = ForeignKey.SET_NULL,
    ),
    ForeignKey(
      entity = ChapterEntity::class,
      parentColumns = ["chapter_id"],
      childColumns = ["chapter_id"],
      onDelete = ForeignKey.SET_NULL,
    ),
  ],
  indices = [
    Index(value = ["course_id"]),
    Index(value = ["level_id"]),
    Index(value = ["chapter_id"]),
  ],
)
data class AssessmentEntity(
  @PrimaryKey
  @ColumnInfo(name = "assessment_id")
  val assessmentId: String,
  @ColumnInfo(name = "course_id")
  val courseId: String? = null,
  @ColumnInfo(name = "level_id")
  val levelId: String? = null,
  @ColumnInfo(name = "chapter_id")
  val chapterId: String? = null,
  @ColumnInfo(name = "title")
  val title: String,
  @ColumnInfo(name = "title_fa")
  val titleFa: String = "",
  @ColumnInfo(name = "passing_score_percent")
  val passingScorePercent: Int = 70,
  @ColumnInfo(name = "time_limit_minutes")
  val timeLimitMinutes: Int? = null,
  @ColumnInfo(name = "sort_order")
  val sortOrder: Int = 0,
)

@Entity(
  tableName = "questions",
  foreignKeys = [
    ForeignKey(
      entity = AssessmentEntity::class,
      parentColumns = ["assessment_id"],
      childColumns = ["assessment_id"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["assessment_id"]), Index(value = ["sort_order"])],
)
data class QuestionEntity(
  @PrimaryKey
  @ColumnInfo(name = "question_id")
  val questionId: String,
  @ColumnInfo(name = "assessment_id")
  val assessmentId: String,
  @ColumnInfo(name = "prompt")
  val prompt: String,
  @ColumnInfo(name = "prompt_fa")
  val promptFa: String = "",
  @ColumnInfo(name = "question_type")
  val questionType: String = "single_choice",
  @ColumnInfo(name = "explanation")
  val explanation: String = "",
  @ColumnInfo(name = "points")
  val points: Int = 1,
  @ColumnInfo(name = "sort_order")
  val sortOrder: Int = 0,
)

@Entity(
  tableName = "answer_options",
  foreignKeys = [
    ForeignKey(
      entity = QuestionEntity::class,
      parentColumns = ["question_id"],
      childColumns = ["question_id"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["question_id"]), Index(value = ["sort_order"])],
)
data class AnswerOptionEntity(
  @PrimaryKey
  @ColumnInfo(name = "option_id")
  val optionId: String,
  @ColumnInfo(name = "question_id")
  val questionId: String,
  @ColumnInfo(name = "label")
  val label: String,
  @ColumnInfo(name = "label_fa")
  val labelFa: String = "",
  @ColumnInfo(name = "is_correct")
  val isCorrect: Boolean = false,
  @ColumnInfo(name = "sort_order")
  val sortOrder: Int = 0,
)

@Entity(
  tableName = "assessment_attempts",
  foreignKeys = [
    ForeignKey(
      entity = AssessmentEntity::class,
      parentColumns = ["assessment_id"],
      childColumns = ["assessment_id"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [
    Index(value = ["assessment_id"]),
    Index(value = ["completed_at"]),
  ],
)
data class AssessmentAttemptEntity(
  @PrimaryKey(autoGenerate = true)
  @ColumnInfo(name = "attempt_id")
  val attemptId: Long = 0L,
  @ColumnInfo(name = "assessment_id")
  val assessmentId: String,
  @ColumnInfo(name = "score_percent")
  val scorePercent: Int,
  @ColumnInfo(name = "correct_count")
  val correctCount: Int,
  @ColumnInfo(name = "total_questions")
  val totalQuestions: Int,
  @ColumnInfo(name = "passed")
  val passed: Boolean,
  @ColumnInfo(name = "started_at")
  val startedAt: Long,
  @ColumnInfo(name = "completed_at")
  val completedAt: Long,
)
