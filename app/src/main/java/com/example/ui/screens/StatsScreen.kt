package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.QueryBuilder
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BookSummary
import com.example.data.ReadingSessionEntity
import com.example.ui.components.AccessibleSegmentedControl
import com.example.ui.components.semanticHeading
import com.example.ui.theme.BrandCoral
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.isPixelStyle
import com.example.viewmodel.ChartBarData
import com.example.viewmodel.ReaderViewModel
import com.example.viewmodel.StatsPeriod
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
  viewModel: ReaderViewModel,
  modifier: Modifier = Modifier
) {
  val selectedPeriod by viewModel.statsPeriod.collectAsState()
  val sessions by viewModel.allSessions.collectAsState()
  val userProfile by viewModel.userProfile.collectAsState()
  val allBooks by viewModel.allBooks.collectAsState()
  val chapterCounts by viewModel.chapterCountsByBook.collectAsState()

  val statsData = remember(sessions, selectedPeriod, allBooks, chapterCounts) {
    calculateStats(sessions, selectedPeriod, allBooks, chapterCounts)
  }

  val hairline = MaterialTheme.colorScheme.outlineVariant
  val pixelStyle = isPixelStyle

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = "阅读数据",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily,
            letterSpacing = (-0.6).sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semanticHeading()
          )
        },
        actions = {
          val hasStreak = statsData.streakDays > 0
          Surface(
            color = when {
              pixelStyle && hasStreak -> MaterialTheme.colorScheme.tertiaryContainer
              pixelStyle -> MaterialTheme.colorScheme.surfaceContainerHigh
              else -> MaterialTheme.colorScheme.surface
            },
            shape = CircleShape,
            border = if (pixelStyle) null else BorderStroke(0.5.dp, hairline),
            modifier = Modifier.padding(end = 16.dp)
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                Icons.Default.LocalFireDepartment,
                contentDescription = null,
                tint = when {
                  pixelStyle && hasStreak -> MaterialTheme.colorScheme.tertiary
                  pixelStyle -> MaterialTheme.colorScheme.onSurfaceVariant
                  hasStreak -> BrandCoral
                  else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(15.dp)
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "${statsData.streakDays} 天连续",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                  pixelStyle && hasStreak -> MaterialTheme.colorScheme.onTertiaryContainer
                  pixelStyle -> MaterialTheme.colorScheme.onSurfaceVariant
                  else -> MaterialTheme.colorScheme.onSurface
                },
                fontFamily = PlusJakartaSansFontFamily
              )
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background
        )
      )
    },
    modifier = modifier
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .verticalScroll(rememberScrollState())
    ) {
      // Period Selector: Pixel Material 3 Pill Bar vs Apple Segmented Control
      AccessibleSegmentedControl(
        options = StatsPeriod.entries.map { it.label },
        selectedIndex = StatsPeriod.entries.indexOf(selectedPeriod).coerceAtLeast(0),
        onSelect = { index ->
          StatsPeriod.entries.getOrNull(index)?.let { viewModel.setStatsPeriod(it) }
        },
        containerTestTag = "stats_period_tab_row",
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
      )

      Spacer(modifier = Modifier.height(14.dp))

      AnimatedContent(
        targetState = selectedPeriod,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "stats_period_content",
        modifier = Modifier.padding(horizontal = 16.dp)
      ) { period ->
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
          ModernHeroStatsCard(
            period = period,
            totalMinutes = statsData.totalMinutes,
            dailyGoalMinutes = userProfile.dailyGoalMinutes,
            completedBooksCount = statsData.completedBooksCount,
            yearlyGoalBooks = userProfile.yearlyGoalBooks
          )

          if (period == StatsPeriod.YEAR || period == StatsPeriod.TOTAL) {
            YearlyGoalCard(
              completedBooks = statsData.completedBooksCount,
              totalBooksInShelf = allBooks.size,
              goalBooks = userProfile.yearlyGoalBooks
            )
          }

          // Trend Bar Chart Card
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(if (pixelStyle) 24.dp else 18.dp),
            colors = CardDefaults.cardColors(
              containerColor = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
            ),
            border = if (pixelStyle) null else BorderStroke(0.5.dp, hairline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
          ) {
            Column(modifier = Modifier.padding(18.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    Icons.Default.TrendingUp,
                    contentDescription = null,
                    tint = if (pixelStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(17.dp)
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = when (period) {
                      StatsPeriod.DAY -> "今日时段分布（分钟）"
                      StatsPeriod.WEEK -> "本周阅读走势（分钟）"
                      StatsPeriod.MONTH -> "本月周期分布（分钟）"
                      StatsPeriod.YEAR -> "年度月度趋势（分钟）"
                      StatsPeriod.TOTAL -> "书目投入比重"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semanticHeading()
                  )
                }

                Surface(
                  color = if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                  shape = CircleShape
                ) {
                  Text(
                    text = "共 ${statsData.sessionCount} 次",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                  )
                }
              }

              Spacer(modifier = Modifier.height(18.dp))

              ModernBarChart(
                bars = statsData.chartBars,
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 180.dp)
              )
            }
          }

          // Real Metrics 2x2 Grid (Monochrome Apple Books Style)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            ModernMetricMiniCard(
              title = "累计阅读文字",
              value = "${statsData.totalChars} 字",
              subtitle = "基于阅读进度估算",
              icon = Icons.Default.MenuBook,
              modifier = Modifier.weight(1f)
            )
            ModernMetricMiniCard(
              title = "平均单次时长",
              value = "${statsData.avgMinutesPerSession} 分钟",
              subtitle = "专注度指标",
              icon = Icons.Default.QueryBuilder,
              modifier = Modifier.weight(1f)
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            ModernMetricMiniCard(
              title = "实测阅读速度",
              value = if (statsData.charsPerMinute > 0) "${statsData.charsPerMinute} 字/分" else "— 字/分",
              subtitle = if (statsData.charsPerMinute > 0) "依据实际时长计算" else "累积更多时长后显示",
              icon = Icons.Default.Speed,
              modifier = Modifier.weight(1f)
            )
            ModernMetricMiniCard(
              title = "涉猎 / 藏书",
              value = "${statsData.distinctBooksCount} / ${allBooks.size} 本",
              subtitle = "已读完 ${statsData.completedBooksCount} 本",
              icon = Icons.Default.AutoAwesome,
              modifier = Modifier.weight(1f)
            )
          }

          Text(
            text = "阅读足迹",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
              .padding(top = 6.dp, start = 2.dp)
              .semanticHeading()
          )

          if (statsData.recentSessions.isEmpty()) {
            Surface(
              color = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
              shape = RoundedCornerShape(if (pixelStyle) 22.dp else 16.dp),
              border = if (pixelStyle) null else BorderStroke(0.5.dp, hairline),
              modifier = Modifier.fillMaxWidth()
            ) {
              Box(
                modifier = Modifier.padding(28.dp),
                contentAlignment = Alignment.Center
              ) {
                Text(
                  "该周期暂无阅读记录，打开一本书开始记录吧。",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              statsData.recentSessions.take(8).forEach { session ->
                ModernSessionRecordItem(session = session)
              }
            }
          }

          Spacer(modifier = Modifier.height(116.dp))
        }
      }
    }
  }
}

@Composable
fun YearlyGoalCard(
  completedBooks: Int,
  totalBooksInShelf: Int,
  goalBooks: Int
) {
  val safeGoal = goalBooks.coerceAtLeast(1)
  val progress = (completedBooks.toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)
  val pixelStyle = isPixelStyle

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(if (pixelStyle) 24.dp else 18.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
    ),
    border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
  ) {
    Column(modifier = Modifier.padding(18.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            Icons.Default.EmojiEvents,
            contentDescription = null,
            tint = if (pixelStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(17.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "年度读完目标",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semanticHeading()
          )
        }
        Text(
          text = "$completedBooks / $safeGoal 本",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = if (pixelStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
      }
      Spacer(modifier = Modifier.height(10.dp))
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
          .fillMaxWidth()
          .height(if (pixelStyle) 6.dp else 4.dp)
          .clip(CircleShape),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = "书架共 $totalBooksInShelf 本书 · 读至末章并有阅读记录即计入完成",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}

@Composable
fun ModernHeroStatsCard(
  period: StatsPeriod,
  totalMinutes: Int,
  dailyGoalMinutes: Int,
  completedBooksCount: Int,
  yearlyGoalBooks: Int
) {
  val hours = totalMinutes / 60
  val mins = totalMinutes % 60
  val goalProgress = when (period) {
    StatsPeriod.DAY -> if (dailyGoalMinutes > 0) (totalMinutes.toFloat() / dailyGoalMinutes).coerceIn(0f, 1f) else 1f
    StatsPeriod.YEAR, StatsPeriod.TOTAL -> (completedBooksCount.toFloat() / yearlyGoalBooks.coerceAtLeast(1)).coerceIn(0f, 1f)
    else -> null
  }
  val pixelStyle = isPixelStyle
  val primaryColor = MaterialTheme.colorScheme.primary
  val trackColor = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f) else MaterialTheme.colorScheme.outline
  val heroBg = if (pixelStyle) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
  val heroTitleColor = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
  val heroSubColor = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(if (pixelStyle) 28.dp else 20.dp),
    colors = CardDefaults.cardColors(containerColor = heroBg),
    border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 22.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      val heroSubtitle = when {
        period == StatsPeriod.DAY -> "今日目标 $totalMinutes / $dailyGoalMinutes 分钟"
        period == StatsPeriod.YEAR || period == StatsPeriod.TOTAL -> "已读完 $completedBooksCount / $yearlyGoalBooks 本"
        totalMinutes > 0 -> "持续阅读，静水流深"
        else -> "静候翻开今日第一页"
      }
      val heroSummaryDescription = buildString {
        append("${period.label}阅读时长，")
        if (hours > 0) append("$hours 小时 ")
        append("$mins 分钟，")
        append(heroSubtitle)
      }

      Column(
        modifier = Modifier
          .weight(1f)
          .semantics(mergeDescendants = true) {
            contentDescription = heroSummaryDescription
          }
          .testTag("stats_hero_summary")
      ) {
        Text(
          text = "${period.label}阅读时长",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Medium,
          color = heroSubColor,
          fontFamily = PlusJakartaSansFontFamily
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.Bottom) {
          if (hours > 0) {
            Text(
              text = "$hours",
              fontSize = 38.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = PlusJakartaSansFontFamily,
              color = heroTitleColor,
              letterSpacing = (-1.2).sp
            )
            Text(
              text = " 小时 ",
              fontSize = 14.sp,
              fontWeight = FontWeight.Medium,
              color = heroSubColor,
              modifier = Modifier.padding(bottom = 6.dp)
            )
          }
          Text(
            text = "$mins",
            fontSize = 38.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PlusJakartaSansFontFamily,
            color = heroTitleColor,
            letterSpacing = (-1.2).sp
          )
          Text(
            text = " 分钟",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = heroSubColor,
            modifier = Modifier.padding(bottom = 6.dp)
          )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
          text = heroSubtitle,
          style = MaterialTheme.typography.labelSmall,
          color = heroSubColor
        )
      }

      if (goalProgress != null) {
        val fontScale = LocalDensity.current.fontScale
        val ringSize = (66f * fontScale.coerceAtLeast(1f)).dp
        val progressPercent = (goalProgress * 100).toInt()
        val ringDescription = if (period == StatsPeriod.DAY) {
          "今日目标完成 $progressPercent%"
        } else {
          "年度目标完成 $progressPercent%"
        }
        Spacer(modifier = Modifier.width(12.dp))
        Box(
          modifier = Modifier
            .size(ringSize)
            .semantics(mergeDescendants = true) {
              contentDescription = ringDescription
              progressBarRangeInfo = ProgressBarRangeInfo(goalProgress, 0f..1f)
            }
            .testTag("stats_hero_goal_ring"),
          contentAlignment = Alignment.Center
        ) {
          Canvas(modifier = Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val stroke = 5.5.dp.toPx()
            drawArc(
              color = trackColor,
              startAngle = -90f,
              sweepAngle = 360f,
              useCenter = false,
              style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
              color = primaryColor,
              startAngle = -90f,
              sweepAngle = (goalProgress * 360f).coerceAtLeast(if (goalProgress > 0f) 6f else 0f),
              useCenter = false,
              style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
          }
          Text(
            text = "$progressPercent%",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = PlusJakartaSansFontFamily,
            color = heroTitleColor
          )
        }
      }
    }
  }
}

@Composable
fun ModernBarChart(
  bars: List<ChartBarData>,
  modifier: Modifier = Modifier
) {
  if (bars.isEmpty()) {
    Box(modifier = modifier)
    return
  }

  val pixelStyle = isPixelStyle
  val primaryColor = MaterialTheme.colorScheme.primary
  val highlightColor = if (pixelStyle) MaterialTheme.colorScheme.tertiary else BrandCoral
  val neutralColor = MaterialTheme.colorScheme.outline
  val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
  val fontScale = LocalDensity.current.fontScale
  val useHorizontalScroll = bars.size > 7 && fontScale > 1.3f

  val maxVal = remember(bars) {
    bars.maxOfOrNull { it.valueMinutes }?.coerceAtLeast(10f) ?: 10f
  }
  val hasSubsetHighlight = remember(bars) {
    bars.any { it.isHighlighted } && !bars.all { it.isHighlighted }
  }
  val barAreaHeight = 136.dp
  val barMaxHeightDp = 122f

  Box(modifier = modifier) {
    // Decorative background grid lines
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(barAreaHeight)
        .clearAndSetSemantics {}
    ) {
      val gridLines = 3
      for (g in 1..gridLines) {
        val lineY = size.height * (1f - g.toFloat() / (gridLines + 1))
        drawLine(
          color = gridColor,
          start = Offset(0f, lineY),
          end = Offset(size.width, lineY),
          strokeWidth = 0.5.dp.toPx()
        )
      }
    }

    val rowModifier = if (useHorizontalScroll) {
      Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
    } else {
      Modifier.fillMaxWidth()
    }

    Row(
      modifier = rowModifier,
      horizontalArrangement = Arrangement.spacedBy(if (bars.size > 8) 4.dp else 8.dp),
      verticalAlignment = Alignment.Bottom
    ) {
      bars.forEachIndexed { index, bar ->
        val isCurrentHighlight = hasSubsetHighlight && bar.isHighlighted
        val barColor = when {
          bar.isHighlighted && bar.valueMinutes > 0 -> highlightColor
          bar.valueMinutes > 0 -> primaryColor.copy(alpha = 0.8f)
          else -> neutralColor
        }
        val barHeightDp = (bar.valueMinutes / maxVal * barMaxHeightDp).coerceAtLeast(5f).dp
        val minutesRounded = bar.valueMinutes.toInt()
        val barDescription = buildString {
          append("${bar.label}，${minutesRounded} 分钟")
          if (isCurrentHighlight) append("，当前时段")
        }

        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .then(if (useHorizontalScroll) Modifier.widthIn(min = 44.dp) else Modifier.weight(1f))
            .semantics(mergeDescendants = true) {
              contentDescription = barDescription
            }
            .testTag("stats_chart_bar_$index")
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(barAreaHeight),
            contentAlignment = Alignment.BottomCenter
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              if (isCurrentHighlight) {
                Box(
                  modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(highlightColor)
                )
                Spacer(modifier = Modifier.height(3.dp))
              }
              Box(
                modifier = Modifier
                  .width(if (bars.size > 8) 12.dp else 20.dp)
                  .height(barHeightDp)
                  .clip(RoundedCornerShape(4.dp))
                  .background(barColor)
              )
            }
          }
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = bar.label,
            fontSize = 10.sp,
            fontWeight = if (isCurrentHighlight) FontWeight.Bold else FontWeight.Normal,
            color = if (isCurrentHighlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }
}

@Composable
fun ModernMetricMiniCard(
  title: String,
  value: String,
  subtitle: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  modifier: Modifier = Modifier
) {
  val pixelStyle = isPixelStyle
  Card(
    modifier = modifier.semantics(mergeDescendants = true) {},
    shape = RoundedCornerShape(if (pixelStyle) 22.dp else 16.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
    ),
    border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
          modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (pixelStyle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            icon,
            contentDescription = null,
            tint = if (pixelStyle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(15.dp)
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        fontFamily = PlusJakartaSansFontFamily,
        color = MaterialTheme.colorScheme.onSurface
      )

      Spacer(modifier = Modifier.height(2.dp))

      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}

@Composable
fun ModernSessionRecordItem(session: ReadingSessionEntity) {
  val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
  val durationMin = (session.durationSeconds / 60).coerceAtLeast(1)
  val pixelStyle = isPixelStyle

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .semantics(mergeDescendants = true) {},
    shape = RoundedCornerShape(if (pixelStyle) 20.dp else 14.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (pixelStyle) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
    ),
    border = if (pixelStyle) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
        Box(
          modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (pixelStyle) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            Icons.Default.MenuBook,
            contentDescription = null,
            tint = if (pixelStyle) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(17.dp)
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
          Text(
            text = session.bookTitle,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = "${dateFormat.format(Date(session.startTimeMillis))} · 约 ${session.charactersRead} 字",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      Spacer(modifier = Modifier.width(8.dp))

      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = CircleShape
      ) {
        Text(
          text = "$durationMin 分钟",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          fontFamily = PlusJakartaSansFontFamily,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
      }
    }
  }
}

data class AggregatedStats(
  val totalMinutes: Int,
  val totalChars: Int,
  val sessionCount: Int,
  val avgMinutesPerSession: Int,
  val charsPerMinute: Int,
  val streakDays: Int,
  val distinctBooksCount: Int,
  val completedBooksCount: Int,
  val chartBars: List<ChartBarData>,
  val recentSessions: List<ReadingSessionEntity>
)

fun calculateStats(
  sessions: List<ReadingSessionEntity>,
  period: StatsPeriod,
  allBooks: List<BookSummary>,
  chapterCounts: Map<Long, Int>
): AggregatedStats {
  val now = Calendar.getInstance()

  val filteredSessions = sessions.filter { session ->
    val sessionCal = Calendar.getInstance().apply { timeInMillis = session.startTimeMillis }
    when (period) {
      StatsPeriod.DAY -> {
        sessionCal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
          sessionCal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
      }
      StatsPeriod.WEEK -> {
        sessionCal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
          sessionCal.get(Calendar.WEEK_OF_YEAR) == now.get(Calendar.WEEK_OF_YEAR)
      }
      StatsPeriod.MONTH -> {
        sessionCal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
          sessionCal.get(Calendar.MONTH) == now.get(Calendar.MONTH)
      }
      StatsPeriod.YEAR -> {
        sessionCal.get(Calendar.YEAR) == now.get(Calendar.YEAR)
      }
      StatsPeriod.TOTAL -> true
    }
  }

  val totalSeconds = filteredSessions.sumOf { it.durationSeconds }
  val totalMinutes = (totalSeconds / 60).toInt()
  val totalChars = filteredSessions.sumOf { it.charactersRead }
  val sessionCount = filteredSessions.size
  val avgMin = if (sessionCount > 0) totalMinutes / sessionCount else 0
  val charsPerMinute = if (totalSeconds >= 10) ((totalChars * 60L) / totalSeconds).toInt() else 0
  val distinctBooks = filteredSessions.map { it.bookId }.distinct().size
  val readBookIds = sessions.map { it.bookId }.toSet()
  val completedBooksCount = allBooks.count { book ->
    val totalCh = chapterCounts[book.id] ?: 0
    totalCh > 0 && book.currentChapterIndex >= totalCh - 1 && readBookIds.contains(book.id)
  }

  val streakDays = calculateStreak(sessions)

  val chartBars = when (period) {
    StatsPeriod.DAY -> {
      val buckets = listOf("凌晨", "早晨", "上午", "午后", "傍晚", "深夜")
      buckets.mapIndexed { idx, label ->
        val startH = idx * 4
        val endH = startH + 4
        val mins = filteredSessions.filter { s ->
          val h = Calendar.getInstance().apply { timeInMillis = s.startTimeMillis }.get(Calendar.HOUR_OF_DAY)
          h in startH until endH
        }.sumOf { it.durationSeconds } / 60f
        val currentBucket = now.get(Calendar.HOUR_OF_DAY) / 4
        ChartBarData(label, mins, idx == currentBucket)
      }
    }
    StatsPeriod.WEEK -> {
      val weekDays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
      val todayDow = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
      weekDays.mapIndexed { idx, label ->
        val mins = filteredSessions.filter { s ->
          val cal = Calendar.getInstance().apply { timeInMillis = s.startTimeMillis }
          val dow = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
          dow == idx
        }.sumOf { it.durationSeconds } / 60f
        ChartBarData(label, mins, idx == todayDow)
      }
    }
    StatsPeriod.MONTH -> {
      val weekLabels = listOf("1-7", "8-14", "15-21", "22-28", "29+")
      val currentBucket = ((now.get(Calendar.DAY_OF_MONTH) - 1) / 7).coerceAtMost(4)
      weekLabels.mapIndexed { idx, label ->
        val mins = filteredSessions.filter { s ->
          val cal = Calendar.getInstance().apply { timeInMillis = s.startTimeMillis }
          val bucket = ((cal.get(Calendar.DAY_OF_MONTH) - 1) / 7).coerceAtMost(4)
          bucket == idx
        }.sumOf { it.durationSeconds } / 60f
        ChartBarData(label, mins, currentBucket == idx)
      }
    }
    StatsPeriod.YEAR -> {
      (0..11).map { m ->
        val mins = filteredSessions.filter { s ->
          val cal = Calendar.getInstance().apply { timeInMillis = s.startTimeMillis }
          cal.get(Calendar.MONTH) == m
        }.sumOf { it.durationSeconds } / 60f
        ChartBarData("${m + 1}月", mins, m == now.get(Calendar.MONTH))
      }
    }
    StatsPeriod.TOTAL -> {
      val byBook = filteredSessions.groupBy { it.bookTitle }
      byBook.entries.sortedByDescending { it.value.sumOf { s -> s.durationSeconds } }
        .take(5)
        .map { entry ->
          val mins = entry.value.sumOf { it.durationSeconds } / 60f
          ChartBarData(entry.key.take(4), mins, true)
        }.ifEmpty {
          listOf(ChartBarData("暂无", 0f, false))
        }
    }
  }

  return AggregatedStats(
    totalMinutes = totalMinutes,
    totalChars = totalChars,
    sessionCount = sessionCount,
    avgMinutesPerSession = avgMin,
    charsPerMinute = charsPerMinute,
    streakDays = streakDays,
    distinctBooksCount = distinctBooks,
    completedBooksCount = completedBooksCount,
    chartBars = chartBars,
    recentSessions = filteredSessions
  )
}

fun calculateStreak(sessions: List<ReadingSessionEntity>): Int {
  if (sessions.isEmpty()) return 0
  val daySet = sessions.map { s ->
    val cal = Calendar.getInstance().apply { timeInMillis = s.startTimeMillis }
    "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
  }.toSet()

  var streak = 0
  val checkCal = Calendar.getInstance()
  while (true) {
    val key = "${checkCal.get(Calendar.YEAR)}-${checkCal.get(Calendar.DAY_OF_YEAR)}"
    if (daySet.contains(key)) {
      streak++
      checkCal.add(Calendar.DAY_OF_YEAR, -1)
    } else {
      if (streak == 0) {
        checkCal.add(Calendar.DAY_OF_YEAR, -1)
        val yKey = "${checkCal.get(Calendar.YEAR)}-${checkCal.get(Calendar.DAY_OF_YEAR)}"
        if (daySet.contains(yKey)) {
          streak++
          checkCal.add(Calendar.DAY_OF_YEAR, -1)
          continue
        }
      }
      break
    }
  }
  return streak
}
