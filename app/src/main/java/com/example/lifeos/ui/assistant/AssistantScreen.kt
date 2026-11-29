
package com.example.lifeos.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import com.example.lifeos.service.ai.AiApiService
import com.example.lifeos.service.voice.SpeechRecognitionManager
import com.example.lifeos.service.voice.TextToSpeechManager
import com.example.lifeos.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ChatMessage(
    val message: String,
    val isUser: Boolean
)

@Composable
fun AssistantScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var isListening by remember { mutableStateOf(false) }
    var isTtsReady by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                "Hello! I'm LIFEOS, your personal assistant. How can I help you today?",
                false
            )
        )
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Text-to-Speech
    val textToSpeechManager = remember(context) {
        TextToSpeechManager(context) { ready ->
            isTtsReady = ready
        }
    }

    // Send message to the real LIFEOS AI backend
    fun submitMessage(message: String) {
        val userMessage = message.trim()

        if (userMessage.isBlank() || isLoading) return

        messages.add(ChatMessage(userMessage, true))
        inputText = ""
        errorMessage = ""
        isLoading = true

        coroutineScope.launch {
            try {
                val assistantResponse = withContext(Dispatchers.IO) {
                    AiApiService.sendMessage(userMessage)
                }

                messages.add(
                    ChatMessage(assistantResponse, false)
                )

                if (isTtsReady) {
                    textToSpeechManager.speak(assistantResponse)
                }

            } catch (error: Exception) {
                errorMessage = "Unable to connect to LIFEOS AI. ${error.message ?: "Please try again."}"
            } finally {
                isLoading = false
            }
        }
    }

    // Speech Recognition
    val speechManager = remember(context) {
        SpeechRecognitionManager(
            context = context,
            onResult = { result ->
                submitMessage(result)
            },
            onError = { error ->
                errorMessage = error
            },
            onListeningChanged = { listening ->
                isListening = listening
            }
        )
    }

    // Microphone permission
    val microphonePermissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->
            if (isGranted) {
                errorMessage = ""
                speechManager.startListening()
            } else {
                errorMessage = "Microphone permission is required."
            }
        }

    // Scroll to latest message
    LaunchedEffect(messages.size, isLoading) {
        val lastIndex = messages.lastIndex +
                if (isLoading) 1 else 0

        if (lastIndex >= 0) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    DisposableEffect(speechManager, textToSpeechManager) {
        onDispose {
            speechManager.stopListening()
            textToSpeechManager.shutdown()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = LifeOSBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {

            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) {
                    Text(
                        "← Back",
                        color = LifeOSPurple,
                        fontSize = 16.sp
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Text(
                    "LIFEOS AI",
                    color = LifeOSPurple,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Spacer(modifier = Modifier.weight(1f))

                TextButton(
                    onClick = {
                        textToSpeechManager.stop()
                    }
                ) {
                    Text(
                        "Stop",
                        color = LifeOSPurple,
                        fontSize = 13.sp
                    )
                }
            }

            HorizontalDivider(color = LifeOSOutline)

            // Assistant introduction
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Your Personal Assistant",
                    color = LifeOSText,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    when {
                        isListening -> "Listening... Speak now"
                        isLoading -> "LIFEOS is thinking..."
                        else -> "Chat with LIFEOS"
                    },
                    color = LifeOSMuted,
                    fontSize = 13.sp
                )
            }

            // Conversation
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(messages) { chatMessage ->

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (chatMessage.isUser) {
                            Arrangement.End
                        } else {
                            Arrangement.Start
                        }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (chatMessage.isUser) 18.dp else 4.dp,
                                bottomEnd = if (chatMessage.isUser) 4.dp else 18.dp
                            ),
                            color = if (chatMessage.isUser) {
                                LifeOSPurple
                            } else {
                                LifeOSSurface
                            },
                            modifier = Modifier.widthIn(max = 300.dp)
                        ) {
                            Text(
                                text = chatMessage.message,
                                color = if (chatMessage.isUser) {
                                    androidx.compose.ui.graphics.Color.White
                                } else {
                                    LifeOSText
                                },
                                modifier = Modifier.padding(
                                    horizontal = 16.dp,
                                    vertical = 12.dp
                                ),
                                fontSize = 14.sp,
                                lineHeight = 21.sp
                            )
                        }
                    }
                }

                // AI loading indicator
                if (isLoading) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = LifeOSPurple,
                                strokeWidth = 2.dp
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            Text(
                                "LIFEOS is thinking...",
                                color = LifeOSMuted,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            // Error message
            if (errorMessage.isNotBlank()) {
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }

            // Message input
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LifeOSSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                // Microphone
                Button(
                    onClick = {
                        if (isListening) {
                            speechManager.stopListening()
                        } else {
                            val permissionGranted =
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED

                            if (permissionGranted) {
                                errorMessage = ""
                                speechManager.startListening()
                            } else {
                                microphonePermissionLauncher.launch(
                                    Manifest.permission.RECORD_AUDIO
                                )
                            }
                        }
                    },
                    enabled = !isLoading,
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListening) {
                            MaterialTheme.colorScheme.error
                        } else {
                            LifeOSPurple
                        }
                    )
                ) {
                    Text(
                        if (isListening) "■" else "🎤",
                        fontSize = 20.sp
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Text field
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text("Message LIFEOS...")
                    },
                    shape = RoundedCornerShape(24.dp),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LifeOSPurple,
                        unfocusedBorderColor = LifeOSOutline
                    )
                )

                Spacer(modifier = Modifier.width(8.dp))

                // Send button
                Button(
                    onClick = {
                        submitMessage(inputText)
                    },
                    enabled = inputText.isNotBlank() && !isLoading,
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LifeOSPurple
                    )
                ) {
                    Text("➤", fontSize = 20.sp)
                }
            }
        }
    }
}
