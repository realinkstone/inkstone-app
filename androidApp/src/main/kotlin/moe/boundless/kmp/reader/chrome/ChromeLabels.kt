package moe.boundless.kmp.reader.chrome

import androidx.annotation.StringRes
import moe.boundless.kmp.R

/** The string resource that names a capsule action for a screen reader and a long press. */
@StringRes
internal fun TopActionId.label(): Int =
    when (this) {
        TopActionId.Comments -> R.string.reader_chrome_action_comments
        TopActionId.Direction -> R.string.reader_chrome_action_direction
        TopActionId.ReadingMode -> R.string.reader_chrome_action_reading_mode
        TopActionId.QuickSettings -> R.string.reader_chrome_action_quick_settings
        TopActionId.FontSmaller -> R.string.reader_chrome_action_font_smaller
        TopActionId.FontLarger -> R.string.reader_chrome_action_font_larger
        TopActionId.Layout -> R.string.reader_chrome_action_layout
        TopActionId.Find -> R.string.reader_chrome_action_find
        TopActionId.Bookmark -> R.string.reader_chrome_action_bookmark
        TopActionId.Marks -> R.string.reader_chrome_action_marks
        TopActionId.Translate -> R.string.reader_chrome_action_translate
        TopActionId.ReadAloud -> R.string.reader_chrome_action_read_aloud
    }
