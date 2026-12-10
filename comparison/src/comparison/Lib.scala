package comparison

import java.time.{Instant, LocalDate}
import java.util.UUID

/** One JSON library, used the way its docs show: codecs derived with default settings. A codec is None when the library
  * has no instance or derivation for that type out of the box.
  */
abstract class Lib(val name: String, val derivation: String) {
  type Codec[A]

  /** Parses `json`, throwing on any failure. */
  def read[A](json: String, codec: Codec[A]): A
  def write[A](value: A, codec: Codec[A]): String

  /** Whether `error` is how this library reports bad input, as opposed to a crash. */
  def isRejection(error: Throwable): Boolean

  def int: Option[Codec[Int]]
  def long: Option[Codec[Long]]
  def string: Option[Codec[String]]
  def ints: Option[Codec[List[Int]]]
  def intMap: Option[Codec[Map[String, Int]]]
  def uuid: Option[Codec[UUID]]
  def instant: Option[Codec[Instant]]
  def localDate: Option[Codec[LocalDate]]
  def user: Option[Codec[User]]
  def users: Option[Codec[List[User]]]
  def profile: Option[Codec[Profile]]
  def settings: Option[Codec[Settings]]
  def server: Option[Codec[Server]]
  def team: Option[Codec[Team]]
  def event: Option[Codec[Event]]
  def amounts: Option[Codec[Amounts]]
  def color: Option[Codec[Color]]
  def pet: Option[Codec[Pet]]

  /** How the library does each everyday use case that takes a setting; a missing one is not supported. */
  def configured: Map[UseCase, Support]
}

/** A library reports bad input as a value; read rethrows it as this. */
final class Rejected(message: String) extends RuntimeException(message)
