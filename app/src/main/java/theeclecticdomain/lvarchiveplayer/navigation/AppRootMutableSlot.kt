package theeclecticdomain.lvarchiveplayer.navigation

internal class MutableSlot<T>(
    private val getter: () -> T,
    private val setter: (T) -> Unit,
) {
    var value: T
        get() = getter()
        set(newValue) = setter(newValue)
}

internal fun <T> mutableSlot(
    getter: () -> T,
    setter: (T) -> Unit,
): MutableSlot<T> = MutableSlot(getter, setter)
