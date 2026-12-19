package moe.boundless.data.backup.importers.flutter

/**
 * What the Flutter version of the app left in this app's own storage when this app replaced it under the same id: its preferences
 * (shared preferences on Android, user defaults on Apple, every key under `flutter.`) and its store files (the `stores` folder
 * of the application support directory, where its big stores moved). Each platform reads its own; nothing here writes.
 */
public interface FlutterAppData {
    /** Whether the Flutter app's stores are here at all. Cheap. */
    public fun isPresent(): Boolean

    /** The text kept under preference [key] (without the `flutter.` prefix), or null. */
    public fun preference(key: String): String?

    /** Every preference key (without the prefix) that holds text. */
    public fun preferenceKeys(): Set<String>

    /**
     * The text of the store file [key]: the current file, else the copy it set aside as previous, else the legacy copy it kept when it
     * moved the store out of its preferences. Null when there is none.
     */
    public fun blob(key: String): String?
}
