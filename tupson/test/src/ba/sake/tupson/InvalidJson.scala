package ba.sake.tupson

/** Runs `body`, which must fail on malformed JSON; ErrorMessageSuite checks the messages in detail. */
def interceptInvalidJson(body: => Any)(using munit.Location): TupsonException = {
  val error = munit.Assertions.intercept[TupsonException](body)
  munit.Assertions.assert(error.getMessage.startsWith("Invalid JSON"), error.getMessage)
  error
}
