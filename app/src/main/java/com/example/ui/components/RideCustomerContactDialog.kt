package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.core.AppTimeAndCurrency
import com.example.domain.model.Ride
import com.example.domain.model.RideMessage
import com.example.domain.model.RideStatus
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SeaBlueBright
import com.example.ui.theme.SeaBlueContainer
import com.example.ui.theme.SeaBlueDeep
import com.example.ui.theme.SeaBluePrimary
import com.example.ui.theme.SurfaceLight

/**
 * In-app Ride Chat & Quick Message dialog so the driver can message the customer
 * right after accepting a ride (to confirm pickup location) and after arriving at
 * pickup (to inform the customer), plus direct Call and SMS shortcuts.
 */
@Composable
fun RideCustomerContactDialog(
  ride: Ride,
  messages: List<RideMessage>,
  localizedContext: Context,
  onSendMessage: (String) -> Unit,
  onCallCustomer: () -> Unit,
  onSendSms: ((String) -> Unit)?,
  onDismiss: () -> Unit
) {
  val status = ride.statusEnum()
  var draftText by remember { mutableStateOf("") }
  val listState = rememberLazyListState()

  val quickTemplates = remember(status, localizedContext) {
    when (status) {
      RideStatus.DRIVER_ARRIVED -> listOf(
        localizedContext.getString(R.string.quick_msg_arrived),
        localizedContext.getString(R.string.quick_msg_waiting_outside),
        localizedContext.getString(R.string.quick_msg_share_otp)
      )
      else -> listOf(
        localizedContext.getString(R.string.quick_msg_confirm_pickup),
        localizedContext.getString(R.string.quick_msg_on_the_way),
        localizedContext.getString(R.string.quick_msg_share_landmark)
      )
    }
  }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = PureWhite,
      tonalElevation = 6.dp,
      shadowElevation = 12.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .testTag("ride_chat_dialog")
    ) {
      Column {
        // Sea Blue Header with customer name, stage, Call, SMS, and Close buttons
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(
              Brush.horizontalGradient(listOf(SeaBlueDeep, SeaBluePrimary, SeaBlueBright))
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = ride.customerName.ifBlank { localizedContext.getString(R.string.ride_chat_title) },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PureWhite
              )
              Text(
                text = when (status) {
                  RideStatus.DRIVER_ARRIVED -> "Reached pickup • Inform customer"
                  RideStatus.IN_PROGRESS -> "Trip in progress"
                  else -> "Accepted • Confirm pickup location"
                },
                style = MaterialTheme.typography.bodySmall,
                color = PureWhite.copy(alpha = 0.88f)
              )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                onClick = onCallCustomer,
                modifier = Modifier.testTag("chat_header_call_button")
              ) {
                Icon(
                  imageVector = Icons.Default.Call,
                  contentDescription = localizedContext.getString(R.string.call_customer_cta),
                  tint = PureWhite
                )
              }
              if (onSendSms != null) {
                IconButton(
                  onClick = {
                    val defaultSms = quickTemplates.firstOrNull().orEmpty()
                    onSendSms(draftText.ifBlank { defaultSms })
                  },
                  modifier = Modifier.testTag("chat_header_sms_button")
                ) {
                  Icon(
                    imageVector = Icons.Default.Sms,
                    contentDescription = localizedContext.getString(R.string.send_sms_cta),
                    tint = PureWhite
                  )
                }
              }
              IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("chat_header_close_button")
              ) {
                Icon(
                  imageVector = Icons.Default.Close,
                  contentDescription = "Close chat",
                  tint = PureWhite
                )
              }
            }
          }
        }

        // Messages Thread
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp, max = 300.dp)
            .background(SurfaceLight)
            .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
          if (messages.isEmpty()) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 28.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Text(
                text = if (status == RideStatus.DRIVER_ARRIVED) {
                  "Tap a quick message below to inform the customer you have arrived."
                } else {
                  "Tap a quick message below or type to confirm pickup location."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          } else {
            LazyColumn(
              state = listState,
              verticalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              items(messages, key = { it.id.ifBlank { "${it.senderId}_${it.text.hashCode()}" } }) { msg ->
                val isDriver = msg.senderRole.equals("DRIVER", ignoreCase = true)
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = if (isDriver) Arrangement.End else Arrangement.Start
                ) {
                  Surface(
                    shape = RoundedCornerShape(
                      topStart = 16.dp,
                      topEnd = 16.dp,
                      bottomStart = if (isDriver) 16.dp else 4.dp,
                      bottomEnd = if (isDriver) 4.dp else 16.dp
                    ),
                    color = if (isDriver) SeaBluePrimary else PureWhite,
                    tonalElevation = if (isDriver) 0.dp else 2.dp,
                    modifier = Modifier.widthIn(max = 260.dp)
                  ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                      Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isDriver) PureWhite else SeaBlueDeep
                      )
                      Spacer(modifier = Modifier.height(2.dp))
                      Text(
                        text = AppTimeAndCurrency.formatIstDateTime(msg.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDriver) PureWhite.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
                      )
                    }
                  }
                }
              }
            }
          }
        }

        HorizontalDivider(color = SeaBlueContainer)

        // Stage-aware one-tap Quick Message chips
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = if (status == RideStatus.DRIVER_ARRIVED) "Quick Arrival Messages" else "Quick Pickup Messages",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = SeaBlueDeep
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            quickTemplates.forEachIndexed { idx, template ->
              AssistChip(
                onClick = { onSendMessage(template) },
                label = {
                  Text(
                    text = template,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                  )
                },
                colors = AssistChipDefaults.assistChipColors(
                  containerColor = SeaBlueContainer,
                  labelColor = SeaBlueDeep
                ),
                modifier = Modifier.testTag("quick_ride_msg_chip_$idx")
              )
            }
          }

          // Text input + Send button
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = draftText,
              onValueChange = { draftText = it.take(400) },
              placeholder = { Text("Type message to customer...") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("ride_chat_input")
            )
            IconButton(
              onClick = {
                val trimmed = draftText.trim()
                if (trimmed.isNotEmpty()) {
                  onSendMessage(trimmed)
                  draftText = ""
                }
              },
              enabled = draftText.isNotBlank(),
              modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (draftText.isNotBlank()) SeaBluePrimary else SeaBlueContainer)
                .testTag("ride_chat_send_button")
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = "Send message",
                tint = if (draftText.isNotBlank()) PureWhite else SeaBlueDeep
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Shown only when the ride record contains a privacy-masked customer number
 * (e.g., "+91 ******4321") instead of a dialable phone number.
 */
@Composable
fun MaskedPhoneCallFallbackDialog(
  customerName: String,
  maskedPhone: String,
  isArrived: Boolean,
  onSendCallbackRequest: () -> Unit,
  onOpenChat: () -> Unit,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Call $customerName") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Customer phone is privacy-masked (${maskedPhone.ifBlank { "Not shared" }}).",
          style = MaterialTheme.typography.bodyMedium
        )
        Text(
          text = if (isArrived) {
            "Send an instant arrival message or ask the customer to call you right from the in-app chat."
          } else {
            "Use the in-app ride message to confirm the pickup location or request a quick callback."
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSendCallbackRequest()
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = SeaBluePrimary)
      ) {
        Text("Request Call in Chat")
      }
    },
    dismissButton = {
      Row {
        TextButton(onClick = {
          onDismiss()
          onOpenChat()
        }) {
          Text("Open Chat")
        }
        Spacer(modifier = Modifier.width(4.dp))
        TextButton(onClick = onDismiss) {
          Text("Close")
        }
      }
    }
  )
}
