package com.glassedit.domain.model

enum class ToolCategory(val label: String) {
    OPTIMIZE("Optimize"),
    TRANSFORM("Transform"),
    EDIT("Edit"),
    AI("On-Device AI"),
    UTILITY("Utility"),
}

enum class GlassThemeMode(val displayName: String) {
    AMOLED("AMOLED"),
    GLACIER("Glacier"),
    VINTAGE("Vintage"),
}

data class ToolDescriptor(
    val id: String,
    val name: String,
    val category: ToolCategory,
    val description: String,
    val isBatchCapable: Boolean = false,
    val usesAiModel: Boolean = false,
)

data class ImageItem(
    val id: String,
    val uriString: String,
    val displayName: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val lastModifiedEpochMs: Long = 0L,
)

data class AdjustmentParams(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val vibrance: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val sharpness: Float = 0f,
    val noiseReduction: Float = 0f,
    val clarity: Float = 0f,
    val vignette: Float = 0f,
    val curveLift: Float = 0f,
    val curveGamma: Float = 1f,
    val curveGain: Float = 1f,
) {
    val isIdentity: Boolean
        get() = exposure == 0f && contrast == 0f && highlights == 0f &&
            shadows == 0f && vibrance == 0f && saturation == 0f &&
            temperature == 0f && tint == 0f && sharpness == 0f &&
            noiseReduction == 0f && clarity == 0f && vignette == 0f &&
            curveLift == 0f && curveGamma == 1f && curveGain == 1f
}

data class FilterPreset(
    val id: String,
    val name: String,
    val matrix: FloatArray,
    val lutName: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FilterPreset) return false
        return id == other.id && name == other.name &&
            matrix.contentEquals(other.matrix) && lutName == other.lutName
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + matrix.contentHashCode()
        result = 31 * result + (lutName?.hashCode() ?: 0)
        return result
    }
}

data class EditRecipe(
    val adjustments: AdjustmentParams = AdjustmentParams(),
    val filterChain: List<FilterPreset> = emptyList(),
    val rotationDegrees: Float = 0f,
    val fitToRatio: Boolean = false,
    val targetRatioLabel: String? = null,
    val jpegQuality: Int = 90,
)

enum class BatchJobStatus { QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED }

data class BatchJob(
    val id: String,
    val items: List<ImageItem>,
    val toolId: String,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val status: BatchJobStatus = BatchJobStatus.QUEUED,
    val lastError: String? = null,
) {
    val progress: Float
        get() = if (items.isEmpty()) 0f else (completedCount + failedCount).toFloat() / items.size
}

data class PaletteColor(
    val hex: String,
    val argb: Int,
    val population: Int,
    val hsl: FloatArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PaletteColor) return false
        return hex == other.hex && argb == other.argb &&
            population == other.population && hsl.contentEquals(other.hsl)
    }

    override fun hashCode(): Int {
        var result = hex.hashCode()
        result = 31 * result + argb
        result = 31 * result + population
        result = 31 * result + hsl.contentHashCode()
        return result
    }
}

data class PassportPreset(
    val id: String,
    val label: String,
    val widthMm: Int,
    val heightMm: Int,
    val widthPx300Dpi: Int,
    val heightPx300Dpi: Int,
    val ratioLabel: String,
) {
    val aspectRatio: Float get() = widthPx300Dpi.toFloat() / heightPx300Dpi.toFloat()
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

object ToolCatalog {
    // Fit-to-Ratio and Passport Size are integrated directly inside Crop & Rotate.
    val all: List<ToolDescriptor> = listOf(
        ToolDescriptor("compress", "Compress & Target KB", ToolCategory.OPTIMIZE, "Single, batch & exact KB file size limit", isBatchCapable = true),
        ToolDescriptor("adjust", "Adjust, Filters & Curves", ToolCategory.EDIT, "Tone, 19 filters, RGB curves & split-tone", isBatchCapable = true),
        ToolDescriptor("crop_rotate", "Crop, Rotate & Trim", ToolCategory.TRANSFORM, "Crop, rotate, Distort, Passport & auto-trim", isBatchCapable = false),
        ToolDescriptor("cut_merge", "Cut & Merge", ToolCategory.UTILITY, "Visual cut lines, 5-way zoom & landscape/portrait", isBatchCapable = false),
        ToolDescriptor("collage", "Collage", ToolCategory.UTILITY, "2–5 images, shapes, border gap & zoom", isBatchCapable = false),
        ToolDescriptor("layers", "Layers & Objects", ToolCategory.EDIT, "Multi-image layers, transform, opacity & order", isBatchCapable = false),
        ToolDescriptor("draw", "Draw, Brush & Meme", ToolCategory.EDIT, "Draw, erase brush, text stickers & meme bars", isBatchCapable = false),
        ToolDescriptor("a4_id_print", "A4 ID Print", ToolCategory.UTILITY, "Blank A4 page for front & back ID card printing", isBatchCapable = false),
        ToolDescriptor("print_sheet", "Print Sheet", ToolCategory.UTILITY, "Order 2 or 4 pages per A4 sheet with binding margin", isBatchCapable = false),
        ToolDescriptor("photocopier", "Photocopier Scan", ToolCategory.EDIT, "Perspective & B&W / Magic Color photocopy", isBatchCapable = false),
        ToolDescriptor("receipt_stitcher", "Receipt Stitcher", ToolCategory.UTILITY, "Stitch tall receipts or chat screenshots", isBatchCapable = false),
        ToolDescriptor("exif_inspector", "EXIF Inspector", ToolCategory.UTILITY, "Inspect & strip GPS/camera metadata offline", isBatchCapable = false),
        ToolDescriptor("healing_clone", "Healing & Clone", ToolCategory.EDIT, "Sample & tap blemishes with precision loupe", isBatchCapable = false),
        ToolDescriptor("callout_markup", "Callout Annotator", ToolCategory.EDIT, "Arrows, boxes, ovals & numbered step badges", isBatchCapable = false),
        ToolDescriptor("frame_studio", "Frame & Polaroid", ToolCategory.EDIT, "Polaroid captions, mats & gallery borders", isBatchCapable = false),
        ToolDescriptor("barcode_qr", "Barcode Generator", ToolCategory.UTILITY, "Offline Code-39 barcode PNG creator", isBatchCapable = false),
        ToolDescriptor("blank_paper", "Blank Paper PDF", ToolCategory.UTILITY, "Printable A4 ruled, grid, dot & Cornell PDFs", isBatchCapable = false),
        ToolDescriptor("page_stamper", "Header / Page Stamp", ToolCategory.UTILITY, "Add headers, footers & Page X of Y labels", isBatchCapable = false),
        ToolDescriptor("dpi_calc", "Print-Size & DPI", ToolCategory.UTILITY, "Exact cm size at 150/300 DPI before printing", isBatchCapable = false),
        ToolDescriptor("before_after", "Before / After", ToolCategory.UTILITY, "Export side-by-side or split comparisons", isBatchCapable = false),
        ToolDescriptor("contact_sheet", "Contact Sheet PDF", ToolCategory.UTILITY, "Labeled A4 thumbnail index PDF generator", isBatchCapable = false),
        ToolDescriptor("img_forms", "Image Forms", ToolCategory.UTILITY, "Auto-detect & fill form fields on images with signature, date, templates & PDF/PNG/JPEG export", isBatchCapable = false),
        ToolDescriptor("batch_zip", "Batch ZIP Export", ToolCategory.OPTIMIZE, "Bundle clean metadata-free images as ZIP", isBatchCapable = true),
        ToolDescriptor("book_mode", "Book Mode", ToolCategory.EDIT, "Flatten curved book pages & brighten spine shadows", isBatchCapable = false),
        ToolDescriptor("retouch", "Photo Retouch", ToolCategory.EDIT, "Smooth skin, whiten teeth, red-eye & blemishes", isBatchCapable = false),
        ToolDescriptor("signature", "Signature Creator", ToolCategory.UTILITY, "Draw & export transparent PNG signatures", isBatchCapable = false),
        ToolDescriptor("stamp_editor", "Stamp Editor", ToolCategory.UTILITY, "Extract, import, place & move stamps", isBatchCapable = false),
        ToolDescriptor("shadow_removal", "Shadow Removal", ToolCategory.EDIT, "Even out shadows for crisp document reading", isBatchCapable = false),
        ToolDescriptor("batch_rename", "Batch Rename", ToolCategory.UTILITY, "Prefix, suffix, date, regex & case patterns", isBatchCapable = true),
        ToolDescriptor("palette", "Color Palette", ToolCategory.UTILITY, "Pure-Kotlin k-means swatch extractor", isBatchCapable = false),
        ToolDescriptor("ocr", "OCR Text Copy", ToolCategory.AI, "Offline Latin text recognition & copy", usesAiModel = true),
        ToolDescriptor("text_eraser", "Text Eraser", ToolCategory.AI, "Keyword erase, auto OCR or zoomable brush", usesAiModel = true),
        ToolDescriptor("text_blur", "Text Blur", ToolCategory.AI, "Auto OCR or zoomable manual brush blur", usesAiModel = true),
        ToolDescriptor("text_highlight", "Text Highlight", ToolCategory.AI, "Color highlights with exact keyword match", usesAiModel = true),
        ToolDescriptor("text_editor", "Text Editor", ToolCategory.AI, "Find/remove, find/replace or add image text", usesAiModel = true),
        ToolDescriptor("bg_removal", "Background Removal", ToolCategory.AI, "Cutout & background color replacement", usesAiModel = true),
        ToolDescriptor("watermark", "Watermark", ToolCategory.UTILITY, "Live text watermark (corner, center, tiled)", isBatchCapable = true),
        ToolDescriptor("convert", "Format Convert", ToolCategory.OPTIMIZE, "Convert JPEG, PNG, WebP & PDF (EXIF stripped)", isBatchCapable = true),
    )


    val pdfTools: List<ToolDescriptor> = listOf(
        ToolDescriptor("pdf_convert", "Convert Toolkit", ToolCategory.UTILITY, "PDF↔Word · PDF↔PPT · PDF→MD · Text→PDF"),
        ToolDescriptor("pdf_viewer", "PDF Reader", ToolCategory.UTILITY, "Full-screen reader with find, highlight, pin & zoom"),
        ToolDescriptor("pdf_merge", "Merge PDF", ToolCategory.UTILITY, "Combine multiple PDFs into one file"),
        ToolDescriptor("pdf_split", "Split PDF", ToolCategory.UTILITY, "Split by page range or export ZIP of 1-page PDFs"),
        ToolDescriptor("pdf_organize", "Organize Pages", ToolCategory.UTILITY, "Reorder, duplicate, rotate, keep/drop & delete even/odd"),
        ToolDescriptor("pdf_rotate", "Rotate PDF", ToolCategory.TRANSFORM, "Rotate this, all or selected PDF pages"),
        ToolDescriptor("pdf_extract_pages", "Extract Pages", ToolCategory.UTILITY, "Extract pages as PDF or save as PNG/JPEG images"),
        ToolDescriptor("pdf_compress", "Compress PDF", ToolCategory.OPTIMIZE, "Shrink PDF size offline with 4 presets"),
        ToolDescriptor("pdf_grayscale", "Grayscale PDF", ToolCategory.OPTIMIZE, "Convert color PDFs to crisp black & white"),
        ToolDescriptor("pdf_sign", "Sign PDF", ToolCategory.EDIT, "Draw & live-position signature on any or all pages"),
        ToolDescriptor("pdf_watermark", "Watermark PDF", ToolCategory.UTILITY, "Live-preview diagonal, center or tiled text watermark"),
        ToolDescriptor("pdf_page_numbers", "Page Numbers", ToolCategory.UTILITY, "Live-preview Page X of Y, headers & footers"),
        ToolDescriptor("pdf_crop", "Crop PDF", ToolCategory.TRANSFORM, "Trim margins up to 47% & change page size (Fit / Shrink)"),
        ToolDescriptor("pdf_redact", "Redact PDF", ToolCategory.EDIT, "Permanent opaque black redaction boxes"),
        ToolDescriptor("pdf_ocr", "OCR PDF", ToolCategory.AI, "Offline Latin text extraction, find, copy & .txt export", usesAiModel = true),
        ToolDescriptor("pdf_repair", "Repair PDF", ToolCategory.UTILITY, "Rebuild & normalize damaged or bloated PDFs"),
        ToolDescriptor("pdf_protect", "Protect PDF", ToolCategory.UTILITY, "Encrypt & password-protect PDFs offline (RC4-128)"),
        ToolDescriptor("pdf_forms", "PDF Forms", ToolCategory.EDIT, "Auto-detect fields, add text/checkbox/choice/list & fill PDFs"),
        ToolDescriptor("pdf_zip", "ZIP Archive PDF", ToolCategory.UTILITY, "Bundle & AES-encrypt PDFs into a ZIP archive", isBatchCapable = true),
    )

    val crossTools: List<ToolDescriptor> = listOf(
        ToolDescriptor("cross_zip", "ZIP Archive", ToolCategory.UTILITY, "Archive & AES-encrypt folders and non-media files", isBatchCapable = true),
        ToolDescriptor("cross_encrypt", "AES Encrypt", ToolCategory.UTILITY, "Password-encrypt & decrypt archives/files with AES-256"),
        ToolDescriptor("cross_storage", "Storage Browser", ToolCategory.UTILITY, "Browse private app folder with Share-In & Share-Out"),
        ToolDescriptor("cross_word_count", "Word & Read Time", ToolCategory.UTILITY, "Word, character, sentence & reading-time counter"),
        ToolDescriptor("cross_markdown", "Markdown Preview", ToolCategory.EDIT, "Live preview & local export to PDF or HTML"),
        ToolDescriptor("cross_data_tools", "Data Formatter", ToolCategory.UTILITY, "JSON, XML, YAML & CSV: format, minify & validate"),
    )

    val audioTools: List<ToolDescriptor> = listOf(
        ToolDescriptor("audio_trim_merge", "Trim, Cut & Merge", ToolCategory.EDIT, "Type start/end, cut middle & merge M4A/MP3/WAV/OGG + waveform", isBatchCapable = false),
        ToolDescriptor("audio_normalize", "Normalize & Gain", ToolCategory.OPTIMIZE, "Peak normalize or gain slider with batch normalize", isBatchCapable = true),
        ToolDescriptor("audio_convert", "Format Convert", ToolCategory.OPTIMIZE, "Convert M4A, MP3, WAV & OGG with batch convert", isBatchCapable = true),
        ToolDescriptor("audio_channels", "Mono / Stereo", ToolCategory.TRANSFORM, "Mono↔Stereo, keep left or keep right", isBatchCapable = true),
        ToolDescriptor("audio_highpass", "High-Pass Filter", ToolCategory.EDIT, "Drop rumble & handling noise cleanly", isBatchCapable = true),
        ToolDescriptor("audio_speed", "Speed (0.25×–3×)", ToolCategory.TRANSFORM, "Adjust audio playback speed from 0.25× to 3×", isBatchCapable = true),
        ToolDescriptor("audio_compress", "Compress & Fit MB", ToolCategory.OPTIMIZE, "Quality slider, batch & fit under target size", isBatchCapable = true),
        ToolDescriptor("audio_tags", "Tags & Cover Art", ToolCategory.UTILITY, "Title, artist, album, add/strip cover art (batch)", isBatchCapable = true),
        ToolDescriptor("audio_fade", "Fade In / Out", ToolCategory.EDIT, "Smooth fade in & fade out envelope", isBatchCapable = true),
    )

    val videoTools: List<ToolDescriptor> = listOf(
        ToolDescriptor("video_trim_cut", "Trim & Cut", ToolCategory.EDIT, "Type start/end, cut middle & close the gap"),
        ToolDescriptor("video_edit_join", "Edit & Join Clips", ToolCategory.EDIT, "Rotate, mute, resolution, audio track & crossfade join", isBatchCapable = true),
        ToolDescriptor("video_extract_audio", "Extract Audio", ToolCategory.UTILITY, "Extract audio track straight into Audio Toolkit"),
        ToolDescriptor("video_gif_webp", "GIF / WebP Clip", ToolCategory.OPTIMIZE, "Short clip to GIF or animated WebP with width/FPS cap"),
        ToolDescriptor("video_scale_down", "Scale Down Only", ToolCategory.TRANSFORM, "1080p or 720p only — zero fake upscaling", isBatchCapable = true),
        ToolDescriptor("video_speed", "Speed (0.25×–3×)", ToolCategory.TRANSFORM, "Adjust video speed from 0.25× to 3×", isBatchCapable = true),
        ToolDescriptor("video_aspect", "Aspect Ratio", ToolCategory.TRANSFORM, "Presets: Original, 1:1, 4:5, 9:16 & 16:9", isBatchCapable = true),
        ToolDescriptor("video_strip_meta", "Strip Metadata", ToolCategory.UTILITY, "Remove location & other metadata offline", isBatchCapable = true),
        ToolDescriptor("video_save_frame", "Save Frame", ToolCategory.UTILITY, "Grab any single frame as PNG or JPEG"),
        ToolDescriptor("video_titles", "Burned-In Titles", ToolCategory.EDIT, "Add timed titles with start and end times"),
        ToolDescriptor("video_blur_box", "Blur / Cover Box", ToolCategory.EDIT, "Blur or cover face, plate or screen (clip or range)"),
        ToolDescriptor("video_compress", "Compress & Fit MB", ToolCategory.OPTIMIZE, "Quality slider, batch & fit under target size", isBatchCapable = true),
        ToolDescriptor("video_slideshow", "Slideshow Maker", ToolCategory.UTILITY, "Still images, per-slide duration & optional audio"),
    )

    val passportPresets: List<PassportPreset> = listOf(
        PassportPreset("general", "General (35×45)", 35, 45, 413, 531, "7:9"),
        PassportPreset("us_visa", "US Visa (51×51)", 51, 51, 600, 600, "1:1"),
        PassportPreset("schengen", "Schengen (35×45)", 35, 45, 413, 531, "7:9"),
        PassportPreset("china", "China (33×48)", 33, 48, 390, 567, "11:16"),
    )

    val aspectRatios: List<Pair<String, Float>> = listOf(
        "1:1" to 1f,
        "4:5" to 4f / 5f,
        "3:2" to 3f / 2f,
        "16:9" to 16f / 9f,
        "9:16" to 9f / 16f,
        "35:45" to 35f / 45f,
    )
}
