package com.example.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.AiProviderMode
import com.example.data.PersonalityMode
import com.example.data.PreferredLanguage
import com.example.data.TtsProviderMode
import com.example.data.safeEnumOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.replayDataStore: DataStore<Preferences> by preferencesDataStore(name = "replay_settings")

data class ReplayUserSettings(
    val aiProviderMode: AiProviderMode = AiProviderMode.GEMINI_AI_LOGIC,
    val ttsProviderMode: TtsProviderMode = TtsProviderMode.ANDROID_DEFAULT,
    val selectedVoiceName: String = "",
    val speechSpeed: Float = 0.98f,
    val speechPitch: Float = 0.84f,
    val speechVolume: Float = 1.0f,
    val continuousConversation: Boolean = false,
    val pushToTalkMode: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val announceNotifications: Boolean = false,
    val listeningTimeoutSec: Int = 8,
    val preferredLanguage: PreferredLanguage = PreferredLanguage.AUTO,
    val personalityMode: PersonalityMode = PersonalityMode.JARVIS_CALM
)

class LocalPreferencesStore(context: Context) {
    private val dataStore = context.applicationContext.replayDataStore

    val settingsFlow: Flow<ReplayUserSettings> = dataStore.data.map { prefs ->
        ReplayUserSettings(
            aiProviderMode = safeEnumOf(prefs[KEY_AI_PROVIDER], AiProviderMode.GEMINI_AI_LOGIC),
            ttsProviderMode = safeEnumOf(prefs[KEY_TTS_PROVIDER], TtsProviderMode.ANDROID_DEFAULT),
            selectedVoiceName = prefs[KEY_VOICE_NAME].orEmpty(),
            speechSpeed = (prefs[KEY_SPEECH_SPEED] ?: 0.98f).coerceIn(0.5f, 2.0f),
            speechPitch = (prefs[KEY_SPEECH_PITCH] ?: 0.84f).coerceIn(0.5f, 1.5f),
            speechVolume = (prefs[KEY_SPEECH_VOLUME] ?: 1.0f).coerceIn(0.1f, 1.0f),
            continuousConversation = prefs[KEY_CONTINUOUS_CONV] ?: false,
            pushToTalkMode = prefs[KEY_PUSH_TO_TALK] ?: false,
            wakeWordEnabled = prefs[KEY_WAKE_WORD] ?: false,
            announceNotifications = prefs[KEY_ANNOUNCE_NOTIF] ?: false,
            listeningTimeoutSec = (prefs[KEY_LISTEN_TIMEOUT] ?: 8).coerceIn(4, 20),
            preferredLanguage = safeEnumOf(prefs[KEY_LANGUAGE], PreferredLanguage.AUTO),
            personalityMode = safeEnumOf(prefs[KEY_PERSONALITY], PersonalityMode.JARVIS_CALM)
        )
    }

    suspend fun updateSettings(transform: (ReplayUserSettings) -> ReplayUserSettings) {
        dataStore.edit { prefs ->
            val current = ReplayUserSettings(
                aiProviderMode = safeEnumOf(prefs[KEY_AI_PROVIDER], AiProviderMode.GEMINI_AI_LOGIC),
                ttsProviderMode = safeEnumOf(prefs[KEY_TTS_PROVIDER], TtsProviderMode.ANDROID_DEFAULT),
                selectedVoiceName = prefs[KEY_VOICE_NAME].orEmpty(),
                speechSpeed = prefs[KEY_SPEECH_SPEED] ?: 0.98f,
                speechPitch = prefs[KEY_SPEECH_PITCH] ?: 0.84f,
                speechVolume = prefs[KEY_SPEECH_VOLUME] ?: 1.0f,
                continuousConversation = prefs[KEY_CONTINUOUS_CONV] ?: false,
                pushToTalkMode = prefs[KEY_PUSH_TO_TALK] ?: false,
                wakeWordEnabled = prefs[KEY_WAKE_WORD] ?: false,
                announceNotifications = prefs[KEY_ANNOUNCE_NOTIF] ?: false,
                listeningTimeoutSec = prefs[KEY_LISTEN_TIMEOUT] ?: 8,
                preferredLanguage = safeEnumOf(prefs[KEY_LANGUAGE], PreferredLanguage.AUTO),
                personalityMode = safeEnumOf(prefs[KEY_PERSONALITY], PersonalityMode.JARVIS_CALM)
            )
            val updated = transform(current)
            prefs[KEY_AI_PROVIDER] = updated.aiProviderMode.name
            prefs[KEY_TTS_PROVIDER] = updated.ttsProviderMode.name
            prefs[KEY_VOICE_NAME] = updated.selectedVoiceName
            prefs[KEY_SPEECH_SPEED] = updated.speechSpeed.coerceIn(0.5f, 2.0f)
            prefs[KEY_SPEECH_PITCH] = updated.speechPitch.coerceIn(0.5f, 1.5f)
            prefs[KEY_SPEECH_VOLUME] = updated.speechVolume.coerceIn(0.1f, 1.0f)
            prefs[KEY_CONTINUOUS_CONV] = updated.continuousConversation
            prefs[KEY_PUSH_TO_TALK] = updated.pushToTalkMode
            prefs[KEY_WAKE_WORD] = updated.wakeWordEnabled
            prefs[KEY_ANNOUNCE_NOTIF] = updated.announceNotifications
            prefs[KEY_LISTEN_TIMEOUT] = updated.listeningTimeoutSec.coerceIn(4, 20)
            prefs[KEY_LANGUAGE] = updated.preferredLanguage.name
            prefs[KEY_PERSONALITY] = updated.personalityMode.name
        }
    }

    private companion object {
        val KEY_AI_PROVIDER = stringPreferencesKey("ai_provider_mode")
        val KEY_TTS_PROVIDER = stringPreferencesKey("tts_provider_mode")
        val KEY_VOICE_NAME = stringPreferencesKey("selected_voice_name")
        val KEY_SPEECH_SPEED = floatPreferencesKey("speech_speed")
        val KEY_SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val KEY_SPEECH_VOLUME = floatPreferencesKey("speech_volume")
        val KEY_CONTINUOUS_CONV = booleanPreferencesKey("continuous_conversation")
        val KEY_PUSH_TO_TALK = booleanPreferencesKey("push_to_talk")
        val KEY_WAKE_WORD = booleanPreferencesKey("wake_word_enabled")
        val KEY_ANNOUNCE_NOTIF = booleanPreferencesKey("announce_notifications")
        val KEY_LISTEN_TIMEOUT = intPreferencesKey("listening_timeout_sec")
        val KEY_LANGUAGE = stringPreferencesKey("preferred_language")
        val KEY_PERSONALITY = stringPreferencesKey("personality_mode")
    }
}
