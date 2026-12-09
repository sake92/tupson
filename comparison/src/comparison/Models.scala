package comparison

import java.time.{Instant, LocalDate}
import java.util.UUID

// Plain models, with no codecs: each library derives its own in comparison.libs.

case class User(name: String, age: Int)
case class Profile(name: String, nick: Option[String])
case class Settings(role: String = "user", tags: List[String] = Nil)
case class Server(host: String, port: Option[Int] = Some(8080))
case class Team(lead: User, members: List[User])
case class Event(id: UUID, at: Instant, day: LocalDate)
case class Amounts(count: Long, price: BigDecimal)

enum Color { case Red, DarkBlue }

sealed trait Pet
case class Cat(name: String) extends Pet
case class Dog(name: String, good: Boolean) extends Pet
case object Fish extends Pet
