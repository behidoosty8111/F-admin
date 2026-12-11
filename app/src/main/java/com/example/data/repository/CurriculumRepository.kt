package com.example.data.repository

import com.example.data.curriculum.ChapterDetailData
import com.example.data.curriculum.CourseDetailData
import com.example.data.curriculum.CourseNode
import com.example.data.curriculum.CurriculumHierarchyEngine
import com.example.data.curriculum.CurriculumResourceState
import com.example.data.curriculum.LessonAdjacentRef
import com.example.data.curriculum.LessonNode
import com.example.data.curriculum.LessonOverviewData
import com.example.data.curriculum.LessonReaderData
import com.example.data.curriculum.LevelDetailData
import com.example.data.curriculum.ModuleDetailData
import com.example.data.local.db.dao.CurriculumDao
import com.example.data.local.db.dao.LearnerProgressDao
import com.example.data.local.db.entity.ChapterEntity
import com.example.data.local.db.entity.CourseEntity
import com.example.data.local.db.entity.CourseLevelEntity
import com.example.data.local.db.entity.LearningObjectiveEntity
import com.example.data.local.db.entity.LessonContentEntity
import com.example.data.local.db.entity.LessonEntity
import com.example.data.local.db.entity.ModuleEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

interface CurriculumRepository {
  fun observePublishedCourses(): Flow<List<CourseEntity>>
  fun observeLevelsForCourse(courseId: String): Flow<List<CourseLevelEntity>>
  fun observeModulesForLevel(levelId: String): Flow<List<ModuleEntity>>
  fun observeChaptersForModule(moduleId: String): Flow<List<ChapterEntity>>
  fun observeLessonsForChapter(chapterId: String): Flow<List<LessonEntity>>

  fun observeCurriculumHierarchy(): Flow<List<CourseNode>>
  fun observeCourseDetail(courseId: String): Flow<CurriculumResourceState<CourseDetailData>>
  fun observeLevelDetail(levelId: String): Flow<CurriculumResourceState<LevelDetailData>>
  fun observeModuleDetail(moduleId: String): Flow<CurriculumResourceState<ModuleDetailData>>
  fun observeChapterDetail(chapterId: String): Flow<CurriculumResourceState<ChapterDetailData>>
  fun observeLessonOverview(lessonId: String): Flow<CurriculumResourceState<LessonOverviewData>>
  fun observeLessonReader(lessonId: String): Flow<CurriculumResourceState<LessonReaderData>>
}

class OfflineCurriculumRepository(
  private val curriculumDao: CurriculumDao,
  private val learnerProgressDao: LearnerProgressDao,
) : CurriculumRepository {

  override fun observePublishedCourses(): Flow<List<CourseEntity>> =
    curriculumDao.observePublishedCourses()

  override fun observeLevelsForCourse(courseId: String): Flow<List<CourseLevelEntity>> =
    curriculumDao.observeLevelsForCourse(courseId)

  override fun observeModulesForLevel(levelId: String): Flow<List<ModuleEntity>> =
    curriculumDao.observeModulesForLevel(levelId)

  override fun observeChaptersForModule(moduleId: String): Flow<List<ChapterEntity>> =
    curriculumDao.observeChaptersForModule(moduleId)

  override fun observeLessonsForChapter(chapterId: String): Flow<List<LessonEntity>> =
    curriculumDao.observeLessonsForChapter(chapterId)

  private fun observeSharedCatalogSnapshot(): Flow<SharedCatalogSnapshot> {
    return combine(
      curriculumDao.observePublishedCourses(),
      curriculumDao.observeAllLevels(),
      curriculumDao.observeAllActiveModules(),
      curriculumDao.observeAllActiveChapters(),
      curriculumDao.observeAllActiveLessons(),
    ) { courses, levels, modules, chapters, lessons ->
      SharedCatalogSnapshot(
        courses = courses,
        levels = levels,
        modules = modules,
        chapters = chapters,
        lessons = lessons,
      )
    }.combine(curriculumDao.observeAllActiveObjectives()) { catalog, objectives ->
      catalog.copy(objectives = objectives)
    }
  }

  override fun observeCurriculumHierarchy(): Flow<List<CourseNode>> {
    return combine(
      observeSharedCatalogSnapshot(),
      learnerProgressDao.observeLessonProgress(),
      learnerProgressDao.observeLevelProgress(),
    ) { catalog, lessonProgress, levelProgress ->
      CurriculumHierarchyEngine.buildHierarchy(
        courses = catalog.courses,
        levels = catalog.levels,
        modules = catalog.modules,
        chapters = catalog.chapters,
        lessons = catalog.lessons,
        objectives = catalog.objectives,
        lessonProgress = lessonProgress,
        levelProgress = levelProgress,
      )
    }
  }

  override fun observeCourseDetail(
    courseId: String,
  ): Flow<CurriculumResourceState<CourseDetailData>> =
    observeCurriculumHierarchy()
      .map<List<CourseNode>, CurriculumResourceState<CourseDetailData>> { courses ->
        val found = courses.firstOrNull { it.course.courseId == courseId }
        if (found == null) {
          CurriculumResourceState.Missing(courseId)
        } else {
          CurriculumResourceState.Success(CourseDetailData(courseNode = found))
        }
      }
      .onStart { emit(CurriculumResourceState.Loading) }
      .catch { error -> emit(CurriculumResourceState.Error(error.message ?: "Unknown error")) }

  override fun observeLevelDetail(
    levelId: String,
  ): Flow<CurriculumResourceState<LevelDetailData>> =
    observeCurriculumHierarchy()
      .map<List<CourseNode>, CurriculumResourceState<LevelDetailData>> { courses ->
        var match: LevelDetailData? = null
        for (courseNode in courses) {
          val levelNode = courseNode.levels.firstOrNull { it.level.levelId == levelId }
          if (levelNode != null) {
            val levelObjectives = levelNode.modules
              .flatMap { it.chapters }
              .flatMap { it.lessons }
              .flatMap { it.objectives }
              .sortedWith(compareBy({ it.sortOrder }, { it.objectiveId }))
            match = LevelDetailData(
              course = courseNode.course,
              levelNode = levelNode,
              objectives = levelObjectives,
            )
            break
          }
        }
        if (match == null) {
          CurriculumResourceState.Missing(levelId)
        } else {
          CurriculumResourceState.Success(match)
        }
      }
      .onStart { emit(CurriculumResourceState.Loading) }
      .catch { error -> emit(CurriculumResourceState.Error(error.message ?: "Unknown error")) }

  override fun observeModuleDetail(
    moduleId: String,
  ): Flow<CurriculumResourceState<ModuleDetailData>> =
    observeCurriculumHierarchy()
      .map<List<CourseNode>, CurriculumResourceState<ModuleDetailData>> { courses ->
        var match: ModuleDetailData? = null
        outer@ for (courseNode in courses) {
          for (levelNode in courseNode.levels) {
            val moduleNode = levelNode.modules.firstOrNull { it.module.moduleId == moduleId }
            if (moduleNode != null) {
              val moduleObjectives = moduleNode.chapters
                .flatMap { it.lessons }
                .flatMap { it.objectives }
                .sortedWith(compareBy({ it.sortOrder }, { it.objectiveId }))
              match = ModuleDetailData(
                course = courseNode.course,
                level = levelNode.level,
                moduleNode = moduleNode,
                objectives = moduleObjectives,
              )
              break@outer
            }
          }
        }
        if (match == null) {
          CurriculumResourceState.Missing(moduleId)
        } else {
          CurriculumResourceState.Success(match)
        }
      }
      .onStart { emit(CurriculumResourceState.Loading) }
      .catch { error -> emit(CurriculumResourceState.Error(error.message ?: "Unknown error")) }

  override fun observeChapterDetail(
    chapterId: String,
  ): Flow<CurriculumResourceState<ChapterDetailData>> =
    observeCurriculumHierarchy()
      .map<List<CourseNode>, CurriculumResourceState<ChapterDetailData>> { courses ->
        var match: ChapterDetailData? = null
        outer@ for (courseNode in courses) {
          for (levelNode in courseNode.levels) {
            for (moduleNode in levelNode.modules) {
              val chapterNode = moduleNode.chapters.firstOrNull { it.chapter.chapterId == chapterId }
              if (chapterNode != null) {
                val chapterObjectives = chapterNode.lessons
                  .flatMap { it.objectives }
                  .sortedWith(compareBy({ it.sortOrder }, { it.objectiveId }))
                match = ChapterDetailData(
                  course = courseNode.course,
                  level = levelNode.level,
                  module = moduleNode.module,
                  chapterNode = chapterNode,
                  objectives = chapterObjectives,
                )
                break@outer
              }
            }
          }
        }
        if (match == null) {
          CurriculumResourceState.Missing(chapterId)
        } else {
          CurriculumResourceState.Success(match)
        }
      }
      .onStart { emit(CurriculumResourceState.Loading) }
      .catch { error -> emit(CurriculumResourceState.Error(error.message ?: "Unknown error")) }

  override fun observeLessonOverview(
    lessonId: String,
  ): Flow<CurriculumResourceState<LessonOverviewData>> =
    observeCurriculumHierarchy()
      .map<List<CourseNode>, CurriculumResourceState<LessonOverviewData>> { courses ->
        val found = findLessonLocation(courses, lessonId)
        if (found == null) {
          CurriculumResourceState.Missing(lessonId)
        } else {
          CurriculumResourceState.Success(
            LessonOverviewData(
              course = found.course,
              level = found.level,
              module = found.module,
              chapter = found.chapter,
              lessonNode = found.lessonNode,
            )
          )
        }
      }
      .onStart { emit(CurriculumResourceState.Loading) }
      .catch { error -> emit(CurriculumResourceState.Error(error.message ?: "Unknown error")) }

  override fun observeLessonReader(
    lessonId: String,
  ): Flow<CurriculumResourceState<LessonReaderData>> =
    combine(
      observeCurriculumHierarchy(),
      curriculumDao.observeLessonContents(lessonId),
      curriculumDao.observePracticalExercises(lessonId),
      learnerProgressDao.observeBookmarkForLesson(lessonId),
      learnerProgressDao.observeNotesForLesson(lessonId),
    ) { courses, contents, exercises, bookmark, notes ->
      val found = findLessonLocation(courses, lessonId)
      if (found == null) {
        CurriculumResourceState.Missing(lessonId)
      } else {
        CurriculumResourceState.Success(
          LessonReaderData(
            course = found.course,
            level = found.level,
            module = found.module,
            chapter = found.chapter,
            lessonNode = found.lessonNode,
            contents = contents,
            practicalExercises = exercises,
            isBookmarked = bookmark != null,
            notes = notes,
            previousLesson = found.previousLesson,
            nextLesson = found.nextLesson,
          )
        )
      }
    }
      .onStart { emit(CurriculumResourceState.Loading) }
      .catch { error -> emit(CurriculumResourceState.Error(error.message ?: "Unknown error")) }

  private fun findLessonLocation(
    courses: List<CourseNode>,
    lessonId: String,
  ): LocatedLesson? {
    for (courseNode in courses) {
      val flattened = mutableListOf<LocatedLessonItem>()
      for (levelNode in courseNode.levels) {
        for (moduleNode in levelNode.modules) {
          for (chapterNode in moduleNode.chapters) {
            for (lessonNode in chapterNode.lessons) {
              flattened += LocatedLessonItem(
                course = courseNode.course,
                level = levelNode.level,
                module = moduleNode.module,
                chapter = chapterNode.chapter,
                lessonNode = lessonNode,
              )
            }
          }
        }
      }
      val targetIndex = flattened.indexOfFirst { it.lessonNode.lesson.lessonId == lessonId }
      if (targetIndex >= 0) {
        val target = flattened[targetIndex]
        val prev = flattened.getOrNull(targetIndex - 1)?.lessonNode?.let { node ->
          LessonAdjacentRef(
            lessonId = node.lesson.lessonId,
            title = node.lesson.title,
            titleFa = node.lesson.titleFa,
            status = node.status,
          )
        }
        val next = flattened.getOrNull(targetIndex + 1)?.lessonNode?.let { node ->
          LessonAdjacentRef(
            lessonId = node.lesson.lessonId,
            title = node.lesson.title,
            titleFa = node.lesson.titleFa,
            status = node.status,
          )
        }
        return LocatedLesson(
          course = target.course,
          level = target.level,
          module = target.module,
          chapter = target.chapter,
          lessonNode = target.lessonNode,
          previousLesson = prev,
          nextLesson = next,
        )
      }
    }
    return null
  }

  private data class LocatedLessonItem(
    val course: CourseEntity,
    val level: CourseLevelEntity,
    val module: ModuleEntity,
    val chapter: ChapterEntity,
    val lessonNode: LessonNode,
  )

  private data class LocatedLesson(
    val course: CourseEntity,
    val level: CourseLevelEntity,
    val module: ModuleEntity,
    val chapter: ChapterEntity,
    val lessonNode: LessonNode,
    val previousLesson: LessonAdjacentRef?,
    val nextLesson: LessonAdjacentRef?,
  )

  private data class SharedCatalogSnapshot(
    val courses: List<CourseEntity> = emptyList(),
    val levels: List<CourseLevelEntity> = emptyList(),
    val modules: List<ModuleEntity> = emptyList(),
    val chapters: List<ChapterEntity> = emptyList(),
    val lessons: List<LessonEntity> = emptyList(),
    val objectives: List<LearningObjectiveEntity> = emptyList(),
  )
}
