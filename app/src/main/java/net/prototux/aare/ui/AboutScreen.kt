package net.prototux.aare.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.BuildConfig
import net.prototux.aare.R

@Composable
private fun LicenceLine() {
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.setup_about_text, net.prototux.aare.BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The About page: what AARE is, links to the project, and everyone who helped build it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AboutScreen() {
    val ctx = LocalContext.current
    Section(stringResource(R.string.about_section_what_title)) {
        Text(stringResource(R.string.about_text), style = MaterialTheme.typography.bodyMedium)
    }
    Spacer(Modifier.height(16.dp))
    Section(stringResource(R.string.about_section_links_title)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(stringResource(R.string.about_link_repository), Icons.Rounded.Code) {
                ctx.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(AboutLinks.REPOSITORY)))
            }
            Pill(stringResource(R.string.about_link_issues), Icons.Rounded.BugReport) {
                ctx.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(AboutLinks.ISSUES)))
            }
            Pill(stringResource(R.string.about_link_discussions), Icons.Rounded.Forum) {
                ctx.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(AboutLinks.DISCUSSIONS)))
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    Section(stringResource(R.string.about_section_thanks_title)) {
        AboutThanks.GROUPS.forEachIndexed { i, group ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Text(stringResource(group.titleRes), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            ThanksHandles(group.handles)
        }
    }
    Spacer(Modifier.height(16.dp))
    Section(stringResource(R.string.about_section_oss_title)) {
        AboutOss.GROUPS.forEachIndexed { i, group ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Text(stringResource(group.titleRes), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            group.components.forEach { OssComponentRow(it) }
        }
    }
    Spacer(Modifier.height(16.dp))
    LicenceLine()
}

/** One open-source component's name and licence; tapping it opens its project or licence page. */
@Composable
private fun OssComponentRow(component: OssComponent) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable { ctx.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(component.url))) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(component.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            component.licence,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** The handles of one Thanks group, wrapped onto as many lines as needed; each opens its GitHub profile. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThanksHandles(handles: List<String>) {
    val ctx = LocalContext.current
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        handles.forEach { handle ->
            Text(
                "@$handle",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { ctx.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(AboutLinks.profile(handle)))) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}
