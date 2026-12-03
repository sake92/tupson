import ba.sake.tupson.{*, given}

// Simple enum: written as a JSON string.
enum Semaphore derives JsonRW {
  case Red, Yellow, Green
}

// Sealed trait: written as an object with a "@type" discriminator.
sealed trait Shape derives JsonRW
case class Circle(radius: Double) extends Shape
case class Rectangle(width: Double, height: Double) extends Shape
case object Point extends Shape

// Custom discriminator key.
@discriminator("kind")
enum Notification derives JsonRW {
  case Email(to: String)
  case Sms(phone: String)
}

@main def sumTypes: Unit = {
  println(Semaphore.Red.toJson()) // "Red"
  println("\"Green\"".parseJson[Semaphore]) // Green

  val shapes: List[Shape] = List(Circle(1.5), Rectangle(2, 3), Point)
  println(shapes.toJson())
  // [{"@type":"Circle","radius":1.5},{"@type":"Rectangle","width":2.0,"height":3.0},{"@type":"Point"}]
  println(shapes.toJson().parseJson[List[Shape]] == shapes) // true

  val notification: Notification = Notification.Sms("+387 61 000 000")
  println(notification.toJson()) // {"kind":"Sms","phone":"+387 61 000 000"}

  try """{"@type":"Triangle"}""".parseJson[Shape]
  catch { case e: ParsingException => println(e.getMessage) }
  // Key '$.@type' with value '"Triangle"' should be one of 'Circle', 'Rectangle', 'Point'
}
