package com.mertcan.colorcanyy.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

/** An icon button, named for screen readers. */
@Composable
fun IconAction(@DrawableRes icon: Int, @StringRes name: Int, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick, modifier.focusRing(), enabled = enabled) { Icon(painterResource(icon), contentDescription = stringResource(name)) }
}
