package moe.boundless.kmp.settings.tracking

/** The test tags of the Tracking page and of the tracking card of a title. */
internal object TrackingTags {
    const val LIST = "tracking_list"
    const val BACK = "tracking_back"
    const val ACCOUNT = "tracking_account"
    const val RETRY = "tracking_retry"
    const val CREDENTIALS_IDENTIFIER = "tracking_credentials_identifier"
    const val CREDENTIALS_PASSWORD = "tracking_credentials_password"
    const val CREDENTIALS_SUBMIT = "tracking_credentials_submit"
    const val CONFIRM_SIGN_OUT = "tracking_confirm_sign_out"
    const val CHECK_NOW = "tracking_check_now"
    const val DROP_AFTER = "tracking_drop_after"

    fun autoLink(tracker: String): String = "tracking_auto_link_$tracker"

    fun autoStatus(tracker: String): String = "tracking_auto_status_$tracker"

    fun library(tracker: String): String = "tracking_library_$tracker"

    fun dropChoice(days: Int): String = "tracking_drop_choice_$days"

    fun row(tracker: String): String = "tracking_row_$tracker"

    fun action(tracker: String): String = "tracking_action_$tracker"

    const val CARD = "track_card"
    const val CARD_REFRESH = "track_card_refresh"
    const val CARD_LINK_ALL = "track_card_link_all"
    const val SEARCH_FIELD = "track_search_field"
    const val EDITOR_REMOVE = "track_editor_remove"
    const val CONFIRM_REMOVE = "track_confirm_remove"

    fun cardRow(tracker: String): String = "track_card_row_$tracker"

    fun result(remoteId: String): String = "track_result_$remoteId"
}
