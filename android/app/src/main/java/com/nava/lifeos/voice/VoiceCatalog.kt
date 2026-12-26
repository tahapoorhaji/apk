package com.nava.lifeos.voice

import com.nova.lifeos.voice.SherpaTtsModelManager
import com.nova.lifeos.voice.VoskModelManager

enum class ModelKind { STT, TTS }

/**
 * Extensible data-driven catalog of verified live-HTTP offline Persian speech models.
 * Adding a new model later requires adding only ONE entry here!
 */
data class VoiceModelSpec(
    val id: String,
    val kind: ModelKind,
    val titleFa: String,
    val titleEn: String,
    val subtitleFa: String,
    val subtitleEn: String,
    val approxSizeMb: Int,
    val primaryMirrors: List<String>,
    val secondaryMirrors: List<String> = emptyList(),
)

object VoiceCatalog {
    val models: List<VoiceModelSpec> = listOf(
        // STT Offline Brains
        VoiceModelSpec(
            id = VoskModelManager.MODEL_FA_042,
            kind = ModelKind.STT,
            titleFa = "وسک فارسی ۰.۴۲ (سریع و سبک)",
            titleEn = "Vosk Persian 0.42 (Fast)",
            subtitleFa = "پیشنهادی برای پاسخ فوری و مصرف کم رم",
            subtitleEn = "Recommended for instant response & low RAM",
            approxSizeMb = 47,
            primaryMirrors = listOf(VoskModelManager.VOSK_FA_042_URL),
        ),
        VoiceModelSpec(
            id = VoskModelManager.MODEL_FA_05,
            kind = ModelKind.STT,
            titleFa = "وسک فارسی ۰.۵ (دقت بالاتر)",
            titleEn = "Vosk Persian 0.5 (Enhanced)",
            subtitleFa = "نسخه جدیدتر با درک بهتر جملات روزمره",
            subtitleEn = "Newer vocabulary for everyday Persian",
            approxSizeMb = 62,
            primaryMirrors = listOf(VoskModelManager.VOSK_FA_05_URL),
        ),
        VoiceModelSpec(
            id = VoskModelManager.MODEL_SHENAVA,
            kind = ModelKind.STT,
            titleFa = "شنوا کوچیک INT8 (دقیق‌ترین آفلاین)",
            titleEn = "Shenava Koochik INT8",
            subtitleFa = "موتور عصبی Sherpa-ONNX مناسب گوشی‌های قوی‌تر",
            subtitleEn = "Sherpa-ONNX neural Persian recognizer",
            approxSizeMb = 126,
            primaryMirrors = listOf(
                VoskModelManager.SHENAVA_MODEL_URL,
                VoskModelManager.SHENAVA_MODEL_MIRROR_URL,
            ),
            secondaryMirrors = listOf(
                VoskModelManager.SHENAVA_TOKENS_URL,
                VoskModelManager.SHENAVA_TOKENS_MIRROR_URL,
            ),
        ),
        // TTS Persian Voices
        VoiceModelSpec(
            id = SherpaTtsModelManager.VOICE_AMIR,
            kind = ModelKind.TTS,
            titleFa = "امیر (صدای طبیعی و گرم)",
            titleEn = "Amir (Natural Male)",
            subtitleFa = "صدای فارسی با وضوح بالا و مکث طبیعی",
            subtitleEn = "Clear, warm offline Piper Persian voice",
            approxSizeMb = 63,
            primaryMirrors = listOf(SherpaTtsModelManager.AMIR_URL),
        ),
        VoiceModelSpec(
            id = SherpaTtsModelManager.VOICE_GYRO,
            kind = ModelKind.TTS,
            titleFa = "جایرو (شفاف و پرانرژی)",
            titleEn = "Gyro (Crisp & Energetic)",
            subtitleFa = "مناسب دستیار سریع و خواندن پیامک‌ها",
            subtitleEn = "Crisp voice suited for quick replies & SMS",
            approxSizeMb = 63,
            primaryMirrors = listOf(SherpaTtsModelManager.GYRO_URL),
        ),
        VoiceModelSpec(
            id = SherpaTtsModelManager.VOICE_GANJI,
            kind = ModelKind.TTS,
            titleFa = "گنجی ادبی (رسمی و شمرده)",
            titleEn = "Ganji Adabi (Formal)",
            subtitleFa = "مناسب متون رسمی، یادآورها و توضیحات",
            subtitleEn = "Measured formal tone for notes & reading",
            approxSizeMb = 63,
            primaryMirrors = listOf(SherpaTtsModelManager.GANJI_URL),
        ),
    )

    fun findById(id: String): VoiceModelSpec? = models.firstOrNull { it.id == id }
}
