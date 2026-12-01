package com.skaldoria.cv
import com.skaldoria.platform.LocalFile as File

data class CvExportResult(
    val file: File,
    val pageCount: Int,
    val fontNotice: String?
)

