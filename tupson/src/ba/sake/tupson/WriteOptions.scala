package ba.sake.tupson

/** How to write JSON: start from [[WriteOptions.default]] and change what you need, e.g.
  * `WriteOptions.default.withSpaces(2).withSort(true)`.
  *
  *   - `spaces`: indentation per nesting level; 0 writes everything on one line.
  *   - `sort`: writes object keys in order.
  *   - `dropNone`: leaves out case class fields that are `None`, unless their default is something else.
  */
final class WriteOptions private (
    val spaces: Int,
    val sort: Boolean,
    val dropNone: Boolean
) {
  // Not a case class, and the constructor is private, so new options can be added without breaking compatibility.

  def withSpaces(spaces: Int): WriteOptions = copy(spaces = spaces)
  def withSort(sort: Boolean): WriteOptions = copy(sort = sort)
  def withDropNone(dropNone: Boolean): WriteOptions = copy(dropNone = dropNone)

  private def copy(spaces: Int = spaces, sort: Boolean = sort, dropNone: Boolean = dropNone): WriteOptions =
    new WriteOptions(spaces, sort, dropNone)

  override def equals(other: Any): Boolean = other match {
    case o: WriteOptions => spaces == o.spaces && sort == o.sort && dropNone == o.dropNone
    case _               => false
  }

  override def hashCode: Int = (spaces, sort, dropNone).##

  override def toString: String = s"WriteOptions(spaces = $spaces, sort = $sort, dropNone = $dropNone)"
}

object WriteOptions {

  /** One line, keys in field order, `None` written as `null`. */
  val default: WriteOptions = new WriteOptions(spaces = 0, sort = false, dropNone = false)
}
