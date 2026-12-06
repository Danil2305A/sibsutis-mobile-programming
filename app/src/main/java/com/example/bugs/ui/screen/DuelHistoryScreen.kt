package com.example.bugs.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.bugs.data.db.dao.DuelDao
import com.example.bugs.data.db.entity.DuelResultEntity
import org.koin.compose.koinInject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DuelHistoryScreen() {
    val duelDao: DuelDao = koinInject()
    val duels by duelDao.observeAllDuels().collectAsState(initial = emptyList())

    val dateFormat = remember {
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
    }

    if (duels.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Пока нет сыгранных дуэлей",
                style = MaterialTheme.typography.bodyLarge
            )
        }
        return
    }

    val wins = duels.count {
        it.technicalWinner == true || (it.technicalWinner == null && it.myScore > it.opponentScore)
    }
    val losses = duels.count {
        it.technicalWinner == false || (it.technicalWinner == null && it.myScore < it.opponentScore)
    }
    val draws = duels.size - wins - losses

    Column(modifier = Modifier.fillMaxSize()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                StatChip(label = "Матчей", value = "${duels.size}")
                StatChip(label = "Побед", value = "$wins")
                StatChip(label = "Поражений", value = "$losses")
                StatChip(label = "Ничьих", value = "$draws")
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            items(duels, key = { it.id }) { duel ->
                DuelHistoryItem(duel = duel, dateFormat = dateFormat)
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DuelHistoryItem(
    duel: DuelResultEntity,
    dateFormat: SimpleDateFormat
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    val (outcomeText, outcomeColor) = when {
        duel.technicalWinner == true -> "Тех. победа" to MaterialTheme.colorScheme.primary
        duel.technicalWinner == false -> "Тех. поражение" to MaterialTheme.colorScheme.error
        duel.myScore > duel.opponentScore -> "Победа" to MaterialTheme.colorScheme.primary
        duel.myScore < duel.opponentScore -> "Поражение" to MaterialTheme.colorScheme.error
        else -> "Ничья" to MaterialTheme.colorScheme.secondary
    }

    val myAccuracy = if (duel.myHits + duel.myMisses == 0) 0f
    else duel.myHits * 100f / (duel.myHits + duel.myMisses)

    val oppAccuracy = if (duel.opponentHits + duel.opponentMisses == 0) 0f
    else duel.opponentHits * 100f / (duel.opponentHits + duel.opponentMisses)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = outcomeText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = outcomeColor
            )
            Text(
                text = dateFormat.format(Date(duel.playedAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${duel.myName}  vs  ${duel.opponentName}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${duel.myScore} : ${duel.opponentScore}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Сложность: ${duel.difficulty.title}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "${duel.myName}: попадания ${duel.myHits}, промахи ${duel.myMisses} (${"%.1f".format(myAccuracy)}%)",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "${duel.opponentName}: попадания ${duel.opponentHits}, промахи ${duel.opponentMisses} (${"%.1f".format(oppAccuracy)}%)",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
