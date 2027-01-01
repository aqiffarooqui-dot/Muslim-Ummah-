package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.viewmodel.MuslimUiState

@Composable
fun RamadanScreen(
    uiState: MuslimUiState,
    modifier: Modifier = Modifier
) {
    val hijri = uiState.currentHijriDate
    val isRamadan = hijri.monthNumber == 9
    val targetYear = if (hijri.monthNumber >= 9 && !isRamadan) hijri.year + 1 else hijri.year
    val heading = if (isRamadan) "Ramadan Mubarak" else "Ramadan $targetYear"

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("ramadan_screen"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Ramadan",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "A calmer, more intentional Ramadan experience",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("ramadan_hero_card"),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF102F35), Color(0xFF145A50), Color(0xFF243B58))
                            )
                        )
                        .padding(22.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.13f)
                            ) {
                                Text(
                                    text = if (isRamadan) "THE BLESSED MONTH" else "GETTING READY",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    color = Color(0xFFE8D6A3),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.NightsStay,
                                contentDescription = "Crescent moon",
                                tint = Color(0xFFE8D6A3),
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Text(
                            text = heading,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = "رمضان كريم",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color(0xFFE8D6A3),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isRamadan)
                                "May this month bring peace, patience and barakah."
                            else
                                "Your dedicated Ramadan space is taking shape. We are preparing thoughtful tools for the month ahead.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.18f))
                        Text(
                            text = "Current Hijri date: ${hijri.day} ${hijri.monthName} ${hijri.year} AH",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Coming soon",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "IN DEVELOPMENT",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Text(
                text = "These tools are previews, not active features yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            RamadanFeatureCard(
                icon = Icons.Default.WbTwilight,
                title = "Suhoor & Iftar",
                subtitle = "Location-based daily timings and clear countdowns."
            )
        }
        item {
            RamadanFeatureCard(
                icon = Icons.Default.CalendarMonth,
                title = "Ramadan Calendar",
                subtitle = "Daily fasting schedule with locally confirmed dates."
            )
        }
        item {
            RamadanFeatureCard(
                icon = Icons.Default.CheckCircle,
                title = "Fasting & Good Deeds",
                subtitle = "A private daily tracker for fasts, prayers and personal goals."
            )
        }
        item {
            RamadanFeatureCard(
                icon = Icons.Default.Bedtime,
                title = "Taraweeh & Night Worship",
                subtitle = "Prayer planning and a simple last-ten-nights checklist."
            )
        }
        item {
            RamadanFeatureCard(
                icon = Icons.Default.VolunteerActivism,
                title = "Ramadan Duas",
                subtitle = "Carefully reviewed duas for suhoor, iftar and daily reflection."
            )
        }
        item {
            RamadanFeatureCard(
                icon = Icons.Default.Favorite,
                title = "Zakat & Giving",
                subtitle = "A transparent giving planner with clear calculation guidance."
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Calendar note",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Ramadan begins according to the verified local moon sighting. Any dates shown by the app will be marked as estimates until confirmed by a trusted local authority.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RamadanFeatureCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(23.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer
            ) {
                Text(
                    text = "Soon",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
