package app.waynephone

/** How many apps a page of All Apps shows, picked in Home Screen Configuration. [TWO_BY_FOUR] is the original. */
enum class AppGrid(val columns: Int, val rows: Int) {
    TWO_BY_FOUR(2, 4),
    TWO_BY_FIVE(2, 5),
    TWO_BY_SIX(2, 6),
    THREE_BY_FIVE(3, 5),
    THREE_BY_SIX(3, 6),
    ;

    val perPage get() = columns * rows
    val label get() = "${columns}x$rows"

    companion object {
        fun from(name: String?) = entries.firstOrNull { it.name == name } ?: TWO_BY_FOUR
    }
}
