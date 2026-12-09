package ca.ilianokokoro.umihi.music.ui.screens.settings.sections

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import ca.ilianokokoro.umihi.music.BuildConfig
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.DiagnosticLog
import ca.ilianokokoro.umihi.music.core.managers.VersionManager
import ca.ilianokokoro.umihi.music.ui.icons.delete
import ca.ilianokokoro.umihi.music.ui.icons.discord
import ca.ilianokokoro.umihi.music.ui.icons.github
import ca.ilianokokoro.umihi.music.ui.icons.info
import ca.ilianokokoro.umihi.music.ui.icons.login
import ca.ilianokokoro.umihi.music.ui.icons.logout
import ca.ilianokokoro.umihi.music.ui.icons.text_snippet
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingSpacer
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingsItem
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingsSection

@Composable
fun AppInfoSection() {
    val uriHandler = LocalUriHandler.current

    SettingsSection(
        title = stringResource(R.string.app_info)
    ) {
        SettingsItem(
            title = stringResource(R.string.current_version),
            subtitle = VersionManager.getVersionName(),
            leadingIcon = info,
            onClick = { }
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.github_setting_item_title),
            subtitle = stringResource(R.string.github_setting_item_subtitle),
            leadingIcon = github,
            onClick = { runCatching { uriHandler.openUri(Constants.Url.Github.REPO) } }
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.discord_setting_item_title),
            subtitle = stringResource(R.string.discord_setting_item_subtitle),
            leadingIcon = discord,
            onClick = { runCatching { uriHandler.openUri(Constants.Url.DISCORD_INVITE) } }
        )
    }
}

@Composable
fun DiagnosticsSection(
    onShowLogs: () -> Unit,
) {
    if (BuildConfig.BUILD_TYPE != DiagnosticLog.DIAGNOSTIC_BUILD_TYPE) {
        return
    }

    SettingsSection(
        title = stringResource(R.string.diagnostics)
    ) {
        SettingsItem(
            title = stringResource(R.string.show_logs),
            subtitle = stringResource(R.string.view_the_recorded_diagnostics_logs),
            leadingIcon = text_snippet,
            onClick = onShowLogs
        )
    }
}

@Composable
fun AccountSection(
    isLoggedIn: Boolean,
    onLogOut: () -> Unit,
    onLogIn: () -> Unit,
    onClearLoginInfo: () -> Unit,
) {
    SettingsSection(
        title = stringResource(R.string.account)
    ) {
        if (isLoggedIn) {
            SettingsItem(
                title = stringResource(R.string.log_out),
                subtitle = stringResource(R.string.logged_in_message),
                leadingIcon = logout,
                onClick = onLogOut
            )
        } else {
            SettingsItem(
                title = stringResource(R.string.log_in),
                subtitle = stringResource(R.string.logged_out_message),
                leadingIcon = login,
                onClick = onLogIn
            )
        }
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.clear_login_info),
            subtitle = stringResource(R.string.clear_login_message),
            leadingIcon = delete,
            onClick = onClearLoginInfo
        )
    }
}
