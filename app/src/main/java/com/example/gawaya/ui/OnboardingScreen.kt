package com.example.gawaya.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.gawaya.data.AppLanguage
import com.example.ui.theme.AmiriWordmark

private data class TutorialStep(
    val icon: ImageVector,
    val titleRes: Int,
    val bodyRes: Int
)

/**
 * The full tour. One page per feature, in the order a new person will meet them,
 * then a short note on permissions. Replayable from Settings.
 */
@Composable
private fun tutorialSteps(): List<TutorialStep> = listOf(
    TutorialStep(GawayaIcons.Add, R.string.tut_save_title, R.string.tut_save_body),
    TutorialStep(GawayaIcons.Search, R.string.tut_search_title, R.string.tut_search_body),
    TutorialStep(GawayaIcons.FolderOpen, R.string.tut_collections_title, R.string.tut_collections_body),
    TutorialStep(GawayaIcons.Lock, R.string.tut_vault_title, R.string.tut_vault_body),
    TutorialStep(GawayaIcons.QrCode, R.string.tut_cards_title, R.string.tut_cards_body),
    TutorialStep(GawayaIcons.Alarm, R.string.tut_reminders_title, R.string.tut_reminders_body),
    TutorialStep(GawayaIcons.Mic, R.string.tut_voice_title, R.string.tut_voice_body),
    TutorialStep(GawayaIcons.Tune, R.string.tut_ai_title, R.string.tut_ai_body),
    TutorialStep(GawayaIcons.OpenInNew, R.string.tut_home_title, R.string.tut_home_body),
    TutorialStep(GawayaIcons.Archive, R.string.tut_backup_title, R.string.tut_backup_body),
    TutorialStep(GawayaIcons.CheckCircle, R.string.tut_permissions_title, R.string.tut_permissions_body)
)

@Composable
fun OnboardingScreen(
    selectedLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onStart: () -> Unit,
    isReplay: Boolean = false
) {
    val steps = tutorialSteps()
    val totalPages = steps.size + 2
    val lastPage = totalPages - 1
    var page by remember { mutableStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            // Top bar: where you are, and a way out
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.tutorial_step, page + 1, totalPages),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (page < lastPage) {
                    TextButton(
                        onClick = { onStart() },
                        modifier = Modifier.testTag("tutorial_skip_button")
                    ) {
                        Text(
                            text = stringResource(R.string.tutorial_skip),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(48.dp))
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                when {
                    page == 0 -> TutorialWelcomePage(
                        selectedLanguage = selectedLanguage,
                        onLanguageChange = onLanguageChange
                    )
                    page == lastPage -> TutorialReadyPage()
                    else -> {
                        val step = steps[page - 1]
                        TutorialFeaturePage(step)
                    }
                }
            }

            TutorialDots(count = totalPages, current = page)

            Spacer(modifier = Modifier.height(16.dp))

            GawayaPrimaryButton(
                text = when {
                    page < lastPage -> stringResource(R.string.tutorial_next)
                    isReplay -> stringResource(R.string.tutorial_done)
                    else -> stringResource(R.string.tutorial_start)
                },
                onClick = {
                    if (page < lastPage) page += 1 else onStart()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(if (page == lastPage) "onboarding_start_button" else "tutorial_next_button")
            )

            if (page > 0) {
                TextButton(
                    onClick = { page -= 1 },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.tutorial_back),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun TutorialWelcomePage(
    selectedLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(76.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(R.drawable.ic_gawaya_mark),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(40.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    Text(
        text = stringResource(R.string.app_name),
        fontFamily = AmiriWordmark,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() }
    )

    Spacer(modifier = Modifier.height(14.dp))

    Text(
        text = stringResource(R.string.tut_welcome_title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center
    )

    Spacer(modifier = Modifier.height(10.dp))

    Text(
        text = stringResource(R.string.tut_welcome_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )

    Spacer(modifier = Modifier.height(24.dp))

    Text(
        text = stringResource(R.string.onboarding_language_label),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() }
    )

    Spacer(modifier = Modifier.height(8.dp))

    GawayaSegmentedControl(
        options = listOf(
            AppLanguage.AR to stringResource(R.string.onboarding_lang_ar),
            AppLanguage.EN to stringResource(R.string.onboarding_lang_en)
        ),
        selected = selectedLanguage,
        onSelect = onLanguageChange,
        optionTestTag = { "onboarding_lang_${it.code}" }
    )
}

@Composable
private fun TutorialFeaturePage(step: TutorialStep) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(84.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = step.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(38.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(22.dp))

    Text(
        text = stringResource(step.titleRes),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() }
    )

    Spacer(modifier = Modifier.height(12.dp))

    Text(
        text = stringResource(step.bodyRes),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        lineHeight = 26.sp
    )
}

@Composable
private fun TutorialReadyPage() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(84.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = GawayaIcons.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(22.dp))

    Text(
        text = stringResource(R.string.tut_ready_title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() }
    )

    Spacer(modifier = Modifier.height(12.dp))

    Text(
        text = stringResource(R.string.tut_ready_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        lineHeight = 26.sp
    )
}

@Composable
private fun TutorialDots(count: Int, current: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until count) {
            val active = i == current
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = if (active) 18.dp else 6.dp, height = 6.dp)
                    .background(
                        color = if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
            )
        }
    }
}
