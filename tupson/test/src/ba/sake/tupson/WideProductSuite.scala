package ba.sake.tupson

// Derivation must not nest generated code per field: wide case classes used to
// overflow the compiler's stack during macro expansion (20 fields at -Xss1m).
class WideProductSuite extends munit.FunSuite {
  import WideProductSuite.*

  test("derive a 120-field product") {
    def field(i: Int) = if i % 2 == 1 then s"\"f$i\":$i" else s"\"f$i\":[\"v$i\"]"
    val json = (1 to 120).map(field).mkString("{", ",", "}")
    val wide = json.parseJson[Wide]
    assertEquals(wide.f119, 119)
    assertEquals(wide.f120, Seq("v120"))
    assertEquals(wide.toJson(), json)

    val requiredOnly = (1 to 120 by 2).map(field).mkString("{", ",", "}").parseJson[Wide]
    assertEquals(requiredOnly.f120, Seq("default"))

    val error = intercept[ParsingException]("{}".parseJson[Wide])
    assertEquals(error.errors.size, 10)
    assertEquals(error.errors.head.path, "$.f1")
  }
}

object WideProductSuite {
  case class Wide(
      f1: Int,
      f2: Seq[String] = Seq("default"),
      f3: Int,
      f4: Seq[String] = Seq("default"),
      f5: Int,
      f6: Seq[String] = Seq("default"),
      f7: Int,
      f8: Seq[String] = Seq("default"),
      f9: Int,
      f10: Seq[String] = Seq("default"),
      f11: Int,
      f12: Seq[String] = Seq("default"),
      f13: Int,
      f14: Seq[String] = Seq("default"),
      f15: Int,
      f16: Seq[String] = Seq("default"),
      f17: Int,
      f18: Seq[String] = Seq("default"),
      f19: Int,
      f20: Seq[String] = Seq("default"),
      f21: Int,
      f22: Seq[String] = Seq("default"),
      f23: Int,
      f24: Seq[String] = Seq("default"),
      f25: Int,
      f26: Seq[String] = Seq("default"),
      f27: Int,
      f28: Seq[String] = Seq("default"),
      f29: Int,
      f30: Seq[String] = Seq("default"),
      f31: Int,
      f32: Seq[String] = Seq("default"),
      f33: Int,
      f34: Seq[String] = Seq("default"),
      f35: Int,
      f36: Seq[String] = Seq("default"),
      f37: Int,
      f38: Seq[String] = Seq("default"),
      f39: Int,
      f40: Seq[String] = Seq("default"),
      f41: Int,
      f42: Seq[String] = Seq("default"),
      f43: Int,
      f44: Seq[String] = Seq("default"),
      f45: Int,
      f46: Seq[String] = Seq("default"),
      f47: Int,
      f48: Seq[String] = Seq("default"),
      f49: Int,
      f50: Seq[String] = Seq("default"),
      f51: Int,
      f52: Seq[String] = Seq("default"),
      f53: Int,
      f54: Seq[String] = Seq("default"),
      f55: Int,
      f56: Seq[String] = Seq("default"),
      f57: Int,
      f58: Seq[String] = Seq("default"),
      f59: Int,
      f60: Seq[String] = Seq("default"),
      f61: Int,
      f62: Seq[String] = Seq("default"),
      f63: Int,
      f64: Seq[String] = Seq("default"),
      f65: Int,
      f66: Seq[String] = Seq("default"),
      f67: Int,
      f68: Seq[String] = Seq("default"),
      f69: Int,
      f70: Seq[String] = Seq("default"),
      f71: Int,
      f72: Seq[String] = Seq("default"),
      f73: Int,
      f74: Seq[String] = Seq("default"),
      f75: Int,
      f76: Seq[String] = Seq("default"),
      f77: Int,
      f78: Seq[String] = Seq("default"),
      f79: Int,
      f80: Seq[String] = Seq("default"),
      f81: Int,
      f82: Seq[String] = Seq("default"),
      f83: Int,
      f84: Seq[String] = Seq("default"),
      f85: Int,
      f86: Seq[String] = Seq("default"),
      f87: Int,
      f88: Seq[String] = Seq("default"),
      f89: Int,
      f90: Seq[String] = Seq("default"),
      f91: Int,
      f92: Seq[String] = Seq("default"),
      f93: Int,
      f94: Seq[String] = Seq("default"),
      f95: Int,
      f96: Seq[String] = Seq("default"),
      f97: Int,
      f98: Seq[String] = Seq("default"),
      f99: Int,
      f100: Seq[String] = Seq("default"),
      f101: Int,
      f102: Seq[String] = Seq("default"),
      f103: Int,
      f104: Seq[String] = Seq("default"),
      f105: Int,
      f106: Seq[String] = Seq("default"),
      f107: Int,
      f108: Seq[String] = Seq("default"),
      f109: Int,
      f110: Seq[String] = Seq("default"),
      f111: Int,
      f112: Seq[String] = Seq("default"),
      f113: Int,
      f114: Seq[String] = Seq("default"),
      f115: Int,
      f116: Seq[String] = Seq("default"),
      f117: Int,
      f118: Seq[String] = Seq("default"),
      f119: Int,
      f120: Seq[String] = Seq("default")
  ) derives JsonRW
}
