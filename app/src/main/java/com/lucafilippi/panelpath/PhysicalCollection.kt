package com.lucafilippi.panelpath

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable internal fun CollectionIcon(owned: Boolean, description: String? = null) {
    Icon(if (owned) Icons.Filled.CollectionsBookmark else Icons.Outlined.CollectionsBookmark,
        contentDescription = description, modifier = Modifier.size(19.dp),
        tint = if (owned) PanelPalette.accent else PanelPalette.muted)
}

@Composable internal fun CollectionToggle(owned: Boolean, title: String, toggle: () -> Unit) {
    IconToggleButton(checked = owned, onCheckedChange = { toggle() }) {
        Box(if (owned) Modifier.background(PanelPalette.editorial, PanelShape.control).padding(7.dp)
            else Modifier) {
            CollectionIcon(owned, stringResource(R.string.physical_issue, title))
        }
    }
}

@Composable internal fun CollectionChip(owned: Boolean, toggle: () -> Unit) {
    FilterChip(selected = owned, onClick = toggle, shape = PanelShape.control,
        leadingIcon = { CollectionIcon(owned) },
        label = { Text(stringResource(R.string.in_collection)) })
}
