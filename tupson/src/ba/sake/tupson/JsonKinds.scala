package ba.sake.tupson

/** The kinds of JSON value a codec reads, as a bit set, so a union can rule out an alternative from the next token
  * alone instead of trying it.
  */
private[tupson] object JsonKinds {
  final val Object = 1
  final val Array = 2
  final val String = 4
  final val Number = 8
  final val Boolean = 16
  final val Null = 32
  final val Any = 63

  /** The kind a value starting with `token` has; 0 for a token no JSON value starts with. */
  def of(token: Byte): Int = token match {
    case '{'       => Object
    case '['       => Array
    case '"'       => String
    case 't' | 'f' => Boolean
    case 'n'       => Null
    case b         => if TupsonReader.isNumber(b) then Number else 0
  }
}
