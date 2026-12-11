package com.example.ui.screens.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.components.FAdminEmptyState
import com.example.core.designsystem.components.FAdminSubScreenTopBar
import com.example.core.designsystem.components.MetricTile
import com.example.core.designsystem.components.ObsidianCard
import com.example.core.designsystem.components.PrimarySapphireButton
import com.example.core.designsystem.components.SapphireAccentCard
import com.example.core.designsystem.components.SectionHeader
import com.example.core.designsystem.components.StatusPill
import com.example.data.local.db.entity.AssessmentAttemptEntity
import com.example.data.local.db.entity.AssessmentEntity
import com.example.data.local.db.entity.DailyLearningPlanEntity
import com.example.data.repository.LearnerDashboardMetrics
import com.example.data.repository.LearningHistoryItem
import com.example.ui.theme.FAdminColors
import com.example.ui.theme.LocalFAdminSpacing
import com.example.ui.theme.LocalFAdminStrings
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Screen: Daily Learning */
@Composable
fun DailyLearningScreen(
  defaultDailyTargetMinutes: Int,
  todayPlan: DailyLearningPlanEntity?,
  planSavedFlag: Boolean,
  onAcknowledgeSaved: () -> Unit,
  onSaveDailyTarget: (minutes: Int, lessons: Int) -> Unit,
  onBack: () -> Unit,
) {
  val strings = LocalFAdminStrings.current
  val spacing = LocalFAdminSpacing.current
  val snackbarHostState = remember { SnackbarHostState() }

  var targetMinutes by remember(todayPlan?.planId, defaultDailyTargetMinutes) {
    mutableIntStateOf(todayPlan?.targetMinutes ?: defaultDailyTargetMinutes)
  }
  var targetLessons by remember(todayPlan?.planId) {
    mutableIntStateOf(todayPlan?.targetLessons ?: 1)
  }

  LaunchedEffect(planSavedFlag) {
    if (planSavedFlag) {
      snackbarHostState.showSnackbar(strings.dailyPlanSavedMessage)
      onAcknowledgeSaved()
    }
  }

  Scaffold(
    containerColor = FAdminColors.ObsidianDeep,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      FAdminSubScreenTopBar(
        title = strings.dailyLearningTitle,
        subtitle = strings.dailyLearningSubtitle,
        onBack = onBack,
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .testTag("daily_learning_screen"),
      contentPadding = PaddingValues(spacing.screenPadding),
      verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
      item {
        SapphireAccentCard {
          Text(
            text = strings.dailyTargetEditorTitle,
            style = MaterialTheme.typography.titleMedium,
            color = FAdminColors.InkPrimary,
          )
          Spacer(modifier = Modifier.height(12.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = strings.dailyTargetMinutesLabel,
              style = MaterialTheme.typography.bodyMedium,
              color = FAdminColors.InkSecondary,
            )
            StatusPill(text = "$targetMinutes ${strings.minutesPerDaySuffix}")
          }
          Slider(
            value = targetMinutes.toFloat(),
            onValueChange = { targetMinutes = ((it / 5f).roundToInt() * 5).coerceIn(5, 120) },
            valueRange = 5f..120f,
            colors = SliderDefaults.colors(
              thumbColor = FAdminColors.SapphireAccent,
              activeTrackColor = FAdminColors.IndigoPrimary,
              inactiveTrackColor = FAdminColors.CharcoalHigh,
            ),
          )
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = strings.dailyTargetLessonsLabel,
              style = MaterialTheme.typography.bodyMedium,
              color = FAdminColors.InkSecondary,
            )
            StatusPill(text = "$targetLessons")
          }
          Slider(
            value = targetLessons.toFloat(),
            onValueChange = { targetLessons = it.roundToInt().coerceIn(1, 10) },
            valueRange = 1f..10f,
            steps = 8,
            colors = SliderDefaults.colors(
              thumbColor = FAdminColors.SapphireAccent,
              activeTrackColor = FAdminColors.IndigoPrimary,
              inactiveTrackColor = FAdminColors.CharcoalHigh,
            ),
          )
          Spacer(modifier = Modifier.height(12.dp))
          PrimarySapphireButton(
            text = strings.dailySavePlanAction,
            onClick = { onSaveDailyTarget(targetMinutes, targetLessons) },
            modifier = Modifier.fillMaxWidth(),
            testTag = "daily_save_plan_btn",
          )
        }
      }

      item {
        FAdminEmptyState(
          title = strings.dailyActivitiesEmptyTitle,
          description = strings.dailyActivitiesEmptyBody,
          icon = Icons.Outlined.CalendarToday,
        )
      }
    }
  }
}

/** Screen 9: Assessments */
@Composable
fun AssessmentsScreen(
  assessments: List<AssessmentEntity>,
  attempts: List<AssessmentAttemptEntity>,
  onBack: () -> Unit,
) {
  val strings = LocalFAdminStrings.current
  val spacing = LocalFAdminSpacing.current
  var selectedTab by remember { mutableIntStateOf(0) }

  Scaffold(
    containerColor = FAdminColors.ObsidianDeep,
    topBar = {
      FAdminSubScreenTopBar(
        title = strings.assessmentsTitle,
        subtitle = strings.assessmentsSubtitle,
        onBack = onBack,
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .testTag("assessments_screen"),
    ) {
      TabRow(
        selectedTabIndex = selectedTab,
        containerColor = FAdminColors.ObsidianElevated,
        contentColor = FAdminColors.SapphireAccent,
        indicator = { tabPositions ->
          TabRowDefaults.SecondaryIndicator(
            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
            color = FAdminColors.SapphireAccent,
          )
        },
      ) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = { Text(strings.assessmentsAvailableTab) },
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = { Text(strings.assessmentsAttemptsTab) },
        )
      }

      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
      ) {
        if (selectedTab == 0) {
          if (assessments.isEmpty()) {
            item {
              FAdminEmptyState(
                title = strings.assessmentsEmptyTitle,
                description = strings.assessmentsEmptyBody,
                icon = Icons.AutoMirrored.Outlined.Assignment,
                showVaultArtwork = true,
              )
            }
          } else {
            items(assessments, key = { it.assessmentId }) { item ->
              ObsidianCard {
                Text(
                  text = item.title,
                  style = MaterialTheme.typography.titleMedium,
                  color = FAdminColors.InkPrimary,
                )
              }
            }
          }
        } else {
          if (attempts.isEmpty()) {
            item {
              FAdminEmptyState(
                title = strings.assessmentsAttemptsEmptyTitle,
                description = strings.assessmentsAttemptsEmptyBody,
                icon = Icons.Outlined.CheckCircleOutline,
              )
            }
          } else {
            items(attempts, key = { it.attemptId }) { attempt ->
              ObsidianCard {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = attempt.assessmentId,
                    style = MaterialTheme.typography.titleMedium,
                    color = FAdminColors.InkPrimary,
                  )
                  StatusPill(
                    text = "${attempt.scorePercent}%",
                    accentColor = if (attempt.passed) FAdminColors.EmeraldSuccess else FAdminColors.AmberWarning,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

/** Screen 10: Learning Progress */
@Composable
fun LearningProgressScreen(
  metrics: LearnerDashboardMetrics,
  attempts: List<AssessmentAttemptEntity>,
  dailyPlansCount: Int,
  onOpenHistory: () -> Unit,
) {
  val strings = LocalFAdminStrings.current
  val spacing = LocalFAdminSpacing.current
  val passedCount = attempts.count { it.passed }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("learning_progress_screen"),
    contentPadding = PaddingValues(spacing.screenPadding),
    verticalArrangement = Arrangement.spacedBy(spacing.md),
  ) {
    item {
      Column {
        Text(
          text = strings.progressTitle,
          style = MaterialTheme.typography.headlineMedium,
          color = FAdminColors.InkPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = strings.progressSubtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = FAdminColors.InkSecondary,
        )
      }
    }

    item {
      SapphireAccentCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = strings.dashboardOverallProgressLabel,
            style = MaterialTheme.typography.titleMedium,
            color = FAdminColors.InkPrimary,
          )
          StatusPill(text = "${metrics.overallProgressPercent}%")
        }
        Spacer(modifier = Modifier.height(10.dp))
        LinearProgressIndicator(
          progress = { (metrics.overallProgressPercent / 100f).coerceIn(0f, 1f) },
          modifier = Modifier
            .fillMaxWidth()
            .height(8.dp),
          color = FAdminColors.SapphireAccent,
          trackColor = FAdminColors.CharcoalHigh,
        )
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
      ) {
        MetricTile(
          label = strings.progressCompletedLessons,
          value = "${metrics.completedLessons}",
          icon = Icons.Outlined.CheckCircleOutline,
          accentColor = FAdminColors.EmeraldSuccess,
          modifier = Modifier.weight(1f),
        )
        MetricTile(
          label = strings.progressAssessmentsPassed,
          value = "$passedCount",
          icon = Icons.AutoMirrored.Outlined.Assignment,
          accentColor = FAdminColors.IndigoPrimary,
          modifier = Modifier.weight(1f),
        )
      }
    }

    item {
      MetricTile(
        label = strings.progressDailyPlansLogged,
        value = "$dailyPlansCount",
        icon = Icons.Outlined.CalendarToday,
        accentColor = FAdminColors.SapphireAccent,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    if (metrics.completedLessons == 0 && attempts.isEmpty()) {
      item {
        FAdminEmptyState(
          title = strings.progressEmptyTitle,
          description = strings.progressEmptyBody,
          icon = Icons.Outlined.Timeline,
          actionLabel = strings.openHistoryAction,
          onAction = onOpenHistory,
        )
      }
    }
  }
}

/** Screen 11: Learning History */
@Composable
fun LearningHistoryScreen(
  history: List<LearningHistoryItem>,
  onBack: () -> Unit,
) {
  val strings = LocalFAdminStrings.current
  val spacing = LocalFAdminSpacing.current
  val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

  Scaffold(
    containerColor = FAdminColors.ObsidianDeep,
    topBar = {
      FAdminSubScreenTopBar(
        title = strings.historyTitle,
        subtitle = strings.historySubtitle,
        onBack = onBack,
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .testTag("learning_history_screen"),
      contentPadding = PaddingValues(spacing.screenPadding),
      verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
      if (history.isEmpty()) {
        item {
          FAdminEmptyState(
            title = strings.historyEmptyTitle,
            description = strings.historyEmptyBody,
            icon = Icons.Outlined.History,
          )
        }
      } else {
        item {
          SectionHeader(title = strings.dashboardRecentActivityTitle)
        }
        items(history, key = { it.id }) { entry ->
          ObsidianCard {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = entry.title,
                  style = MaterialTheme.typography.titleSmall,
                  color = FAdminColors.InkPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                  text = dateFormat.format(Date(entry.timestampMillis)),
                  style = MaterialTheme.typography.bodySmall,
                  color = FAdminColors.InkMuted,
                )
              }
              StatusPill(text = entry.detail)
            }
          }
        }
      }
    }
  }
}
