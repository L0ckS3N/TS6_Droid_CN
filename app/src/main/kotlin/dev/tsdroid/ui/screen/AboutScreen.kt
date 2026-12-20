package dev.tsdroid.ui.screen

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.tsdroid.han.R
import dev.tsdroid.ui.component.AppBackground
import dev.tsdroid.ui.component.AppCard
import dev.tsdroid.ui.component.AppIconButton
import dev.tsdroid.ui.component.CompactTopBar
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class GitHubContributor(
    val login: String,
    val avatarUrl: String,
    val contributions: Int,
)

@Composable
fun AboutScreen(onBack: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        AppBackground()
        AboutContent(onBack = onBack)
    }
}

@Composable
private fun AboutContent(onBack: () -> Unit) {
    val context = LocalContext.current
    val repoUrl = "https://github.com/L0ckS3N/TS6_Droid_CN"
    val upstreamCnUrl = "https://github.com/YUAXI/TS6_Droid_CN"
    val originalRepoUrl = "https://github.com/flamme-demon/TS6_Droid"
    val scrollState = rememberScrollState()

    fun openUrl(target: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target))
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    var contributors by remember { mutableStateOf<List<GitHubContributor>>(emptyList()) }
    var isLoadingContributors by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                val url = URL("https://api.github.com/repos/L0ckS3N/TS6_Droid_CN/contributors")
                val conn = url.openConnection()
                conn.setRequestProperty("User-Agent", "TS6-Droid")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                val json = conn.getInputStream().bufferedReader().use { it.readText() }
                val arr = JSONArray(json)
                val list = mutableListOf<GitHubContributor>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    list.add(
                        GitHubContributor(
                            login = obj.getString("login"),
                            avatarUrl = obj.getString("avatar_url"),
                            contributions = obj.getInt("contributions"),
                        )
                    )
                }
                contributors = list
            } catch (_: Exception) {
            } finally {
                isLoadingContributors = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        CompactTopBar(
            title = stringResource(R.string.about_software),
            height = 56.dp,
            navigationIcon = {
                AppIconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                }
            },
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column {
                        Text(text = stringResource(R.string.about_credits_title), style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = stringResource(R.string.about_credits_desc), style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Column {
                        Text(text = stringResource(R.string.about_enhancement_title), style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = stringResource(R.string.about_enhancement_desc), style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Column {
                        Text(text = stringResource(R.string.about_license_title), style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = stringResource(R.string.about_license_desc), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(text = stringResource(R.string.about_repo_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = stringResource(R.string.about_repo_desc), style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.about_repo_link),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { openUrl(repoUrl) },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.about_upstream_cn_link),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { openUrl(upstreamCnUrl) },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.about_upstream_original_link),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { openUrl(originalRepoUrl) },
                    )
                }
            }

            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(text = stringResource(R.string.about_contributors_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(12.dp))

                    if (isLoadingContributors) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(16.dp)
                        )
                    } else if (contributors.isEmpty()) {
                        Text(
                            text = stringResource(R.string.contributors_load_error),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        contributors.forEach { contributor ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = contributor.avatarUrl,
                                    contentDescription = contributor.login,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contributor.login,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        text = stringResource(R.string.about_contributions_count, contributor.contributions),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AppCard(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = stringResource(R.string.about_warning_title),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.about_warning_desc),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
