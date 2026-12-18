package com.teleprompter.pro.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class ScriptFolder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(tableName = "scripts", indices = [Index("folderId")])
data class Script(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val wordCount: Int = 0,
    val folderId: Long? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

/** Liste ekranı için hafif projeksiyon (tüm metni belleğe almaz). */
data class ScriptItem(
    val id: Long,
    val title: String,
    val preview: String,
    val wordCount: Int,
    val folderId: Long?,
    val updatedAt: Long
)

enum class ScrollMode { CONSTANT, VOICE }

data class PrompterSettings(
    // Okuma / görünüm
    val fontSize: Float = 42f,
    val lineSpacing: Float = 1.35f,
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val bgColor: Int = 0xFF000000.toInt(),
    val bgAlpha: Float = 0.85f,
    val hPadding: Float = 24f,
    val centerText: Boolean = false,
    val mirrorH: Boolean = false,
    val mirrorV: Boolean = false,
    // Kaydırma
    val wpm: Int = 140,
    val mode: ScrollMode = ScrollMode.CONSTANT,
    val voiceLang: String = "tr-TR",
    // Kayan pencere
    val floatAlpha: Float = 0.75f,
    val floatW: Int = 900,
    val floatH: Int = 700,
    val floatX: Int = 60,
    val floatY: Int = 200,
    // Kamera
    val frontCamera: Boolean = true,
    val landscape: Boolean = false,
    val quality: String = "max",   // max | fhd | hd
    val fps: Int = 30,             // 30 | 60
    val grid: Boolean = true,
    val eyeLine: Boolean = true,
    val countdown: Boolean = true
)
