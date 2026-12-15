package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.attemptAutoSignIn
import com.example.auth.findActivity
import com.example.auth.onGoogleSignInClicked
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EditableThemeBackground
import com.example.ui.theme.LocalBackgroundTheme
import com.example.ui.theme.PureFrost
import com.example.ui.theme.SilverMist
import kotlinx.coroutines.Job

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    onToggleLanguage: () -> Unit = {},
    onOpenAppearance: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val credentialManager = remember(activity, context) { CredentialManager.create(activity ?: context) }
    val strings = LocalAppStrings.current
    val bgTheme = LocalBackgroundTheme.current
    val accent = bgTheme.resolvedAccent()
    val accentGlow = bgTheme.resolvedAccentGlow()

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var autoSignInJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) {
        autoSignInJob = attemptAutoSignIn(
            context = activity ?: context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = { /* Keep visible interactive Sign in with Google button */ },
            scope = scope
        )
    }

    EditableThemeBackground {
        // Editorial darkroom camera backdrop blended gently when user hasn't picked a custom photo
        if (bgTheme.customImagePath.isNullOrBlank()) {
            Image(
                painter = painterResource(id = R.drawable.img_auth_hero_1797351272320),
                contentDescription = stringResource(R.string.cd_auth_hero),
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.55f),
                contentScale = ContentScale.Crop
            )
        }

        // Cinematic gradient scrim keeping glass & text razor sharp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x99070709),
                            Color(0x33070709),
                            Color(0x99070709),
                            Color(0xEC070709)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Brand Header + Quick Language & Theme Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(accentGlow)
                    )
                    Text(
                        text = "SNAPROLL",
                        style = MaterialTheme.typography.labelLarge,
                        color = PureFrost,
                        letterSpacing = androidx.compose.ui.unit.TextUnit(2.5f, androidx.compose.ui.unit.TextUnitType.Sp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassPill(
                        onClick = onToggleLanguage,
                        modifier = Modifier.testTag("auth_language_pill"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (strings.language == AppLanguage.VIETNAMESE) "VI" else "EN",
                            style = MaterialTheme.typography.labelMedium,
                            color = PureFrost,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    LiquidGlassPill(
                        onClick = onOpenAppearance,
                        modifier = Modifier.testTag("auth_theme_pill"),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = strings.appearanceTitle,
                            tint = accentGlow,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Bottom Liquid Glass Sign-In Card
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                shape = RoundedCornerShape(30.dp),
                deepTint = true,
                contentPadding = PaddingValues(24.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = strings.authHeadline,
                        style = MaterialTheme.typography.displayLarge,
                        color = PureFrost
                    )
                    Text(
                        text = strings.authSubtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = SilverMist
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AuthFeatureChip(icon = Icons.Filled.Camera, label = strings.featureLuts, modifier = Modifier.weight(1f))
                        AuthFeatureChip(icon = Icons.Filled.PhotoLibrary, label = strings.featureSharedRoll, modifier = Modifier.weight(1f))
                        AuthFeatureChip(icon = Icons.Filled.Lock, label = strings.featureTimedReveal, modifier = Modifier.weight(1f))
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CrimsonError
                        )
                    }

                    Button(
                        onClick = {
                            isLoading = true
                            errorMessage = null
                            val pendingAutoJob = autoSignInJob
                            autoSignInJob = null
                            onGoogleSignInClicked(
                                context = activity ?: context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isLoading = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isLoading = false
                                    errorMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    isLoading = false
                                    errorMessage = strings.authCancelledHint
                                },
                                inFlightAutoSignInJob = pendingAutoJob
                            )
                        },
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("google_sign_in_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = PureFrost
                        )
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = PureFrost,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(
                                text = strings.signInGoogle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthFeatureChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    val accentGlow = LocalBackgroundTheme.current.resolvedAccentGlow()
    LiquidGlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentGlow,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = PureFrost,
                maxLines = 1
            )
        }
    }
}
