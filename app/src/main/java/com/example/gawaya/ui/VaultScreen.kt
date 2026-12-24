package com.example.gawaya.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.gawaya.data.SavedItemEntity

@Composable
fun VaultScreen(
    isUnlocked: Boolean,
    items: List<SavedItemEntity>,
    showVaultHint: Boolean,
    authMessage: String?,
    onUnlockClick: () -> Unit,
    onLockClick: () -> Unit,
    onItemClick: (Long) -> Unit,
    onDismissVaultHint: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenQuickSave: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        GawayaTabTopBar(
            title = stringResource(R.string.tab_vault),
            trailingContent = {
                if (isUnlocked) {
                    TextButton(
                        onClick = onLockClick,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.vault_lock_now),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("vault_settings_button")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        if (!isUnlocked) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = GawayaIcons.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.vault_locked_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                GawayaPrimaryButton(
                    text = stringResource(R.string.vault_unlock_btn),
                    onClick = onUnlockClick,
                    modifier = Modifier.testTag("vault_unlock_button")
                )
                if (!authMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = authMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val imeInsets = WindowInsets.ime.asPaddingValues()
            val bottomScrollPadding = imeInsets.calculateBottomPadding() + 88.dp

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomScrollPadding)
            ) {
                if (showVaultHint) {
                    item(key = "hint_vault") {
                        OneTimeHintBanner(
                            text = stringResource(R.string.hint_vault),
                            onDismiss = onDismissVaultHint
                        )
                    }
                }
                if (items.isEmpty()) {
                    item {
                        EmptyStateView(
                            message = stringResource(R.string.empty_vault),
                            actionLabel = stringResource(R.string.empty_vault_action),
                            onAction = onOpenQuickSave
                        )
                    }
                } else {
                    items(items, key = { it.id }) { item ->
                        SavedItemRow(
                            item = item,
                            isSelected = false,
                            selectionMode = false,
                            onClick = { onItemClick(item.id) },
                            onLongClick = { onItemClick(item.id) }
                        )
                    }
                }
            }
        }
    }
}
