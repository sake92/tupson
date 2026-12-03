package ba.sake.tupson

import scala.quoted.*

// stolen from https://github.com/iRevive/union-derivation/blob/main/modules/core/src/main/scala/io/github/irevive/union/derivation/IsUnion.scala

/** Evidence that `A` is a union type, used to select the union codec. Public because implicit search resolves it at the
  * user's call site: a `private[tupson]` given is deprecated to find there, and Scala 3.10 no longer finds it. Sealed,
  * so the only instances are the ones derived here.
  */
@annotation.implicitNotFound("${A} is not a union type")
sealed trait IsUnion[A]

object IsUnion {

  // the only instance for IsUnion used to avoid overhead
  val singleton: IsUnion[Any] = new IsUnion[Any] {}

  transparent inline given derived[A]: IsUnion[A] = ${ deriveImpl[A] }

  private def deriveImpl[A](using quotes: Quotes, t: Type[A]): Expr[IsUnion[A]] = {
    import quotes.reflect.*
    val tpe: TypeRepr = TypeRepr.of[A]
    tpe.dealias match {
      case o: OrType => '{ IsUnion.singleton.asInstanceOf[IsUnion[A]] }.asExprOf[IsUnion[A]]
      case other     => report.errorAndAbort(s"${tpe.show} is not a Union")
    }
  }

}
