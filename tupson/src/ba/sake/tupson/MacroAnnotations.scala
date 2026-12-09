package ba.sake.tupson

import scala.quoted.*

/** Reads Tupson's annotations at derivation time. */
private[tupson] object MacroAnnotations {

  /** Whether any of `symbols` is annotated with `@fallback`. */
  def isFallback(using Quotes)(symbols: List[quotes.reflect.Symbol]): Boolean = {
    import quotes.reflect.*
    val annotation = TypeRepr.of[fallback].typeSymbol
    symbols.exists(symbol => symbol != Symbol.noSymbol && symbol.hasAnnotation(annotation))
  }

  /** The names in the first `@aliases` found on `symbols`, empty without one. `owner` names the annotated definition in
    * errors. They must be distinct string literals, at least one, none equal to `name`.
    */
  def aliases(using Quotes)(symbols: List[quotes.reflect.Symbol], name: String, owner: String): List[String] = {
    import quotes.reflect.*
    val annotationSymbol = TypeRepr.of[ba.sake.tupson.aliases].typeSymbol
    symbols.iterator.filter(_ != Symbol.noSymbol).flatMap(_.getAnnotation(annotationSymbol)).nextOption() match {
      case None                        => Nil
      case Some(tree @ Apply(_, args)) =>
        val names = args.flatMap { argument =>
          argument.asExprOf[Seq[String]] match {
            case Varargs(values) =>
              values.toList.map { value =>
                value.value.getOrElse(report.errorAndAbort("@aliases requires string literals", value.asTerm.pos))
              }
            case _ => report.errorAndAbort("@aliases requires string literals", argument.pos)
          }
        }
        if names.isEmpty then report.errorAndAbort(s"@aliases of $owner needs at least one alias", tree.pos)
        (name :: names).groupBy(identity).collectFirst { case (repeated, all) if all.size > 1 => repeated }.foreach {
          repeated => report.errorAndAbort(s"@aliases of $owner repeats the name '$repeated'", tree.pos)
        }
        names
      case Some(other) => report.errorAndAbort("Cannot resolve the @aliases annotation", other.pos)
    }
  }
}
