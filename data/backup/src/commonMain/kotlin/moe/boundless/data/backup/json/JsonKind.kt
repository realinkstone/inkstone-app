package moe.boundless.data.backup.json

/** The kind of a JSON value, as the pull tokenizer sees it before reading the value. */
public enum class JsonKind {
    /** A `{...}` object. */
    Object,

    /** A `[...]` array. */
    Array,

    /** A quoted string. */
    String,

    /** A number, integer or not. */
    Number,

    /** `true` or `false`. */
    Boolean,

    /** `null`. */
    Null,
}
