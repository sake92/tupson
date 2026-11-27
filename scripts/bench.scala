//> using scala 3.9.0
//> using dep ba.sake::tupson:0.32.1
//> using dep com.lihaoyi::os-lib:0.11.10

// JMH helpers. Run from the repository root:
//
//   scala-cli scripts/bench.scala -- compare <base-ref> [jmh args...]
//     Benchmarks <base-ref> (in a temporary git worktree) and then the current
//     working tree, one after the other on this machine, and prints the diff.
//     JMH args default to every benchmark: 'ba.sake.tupson.benchmarks.'
//
//   scala-cli scripts/bench.scala -- diff BASE.json HEAD.json
//     Diffs two JMH result files written with `-prof gc -rf json` (raw or stripped).
//
//   scala-cli scripts/bench.scala -- strip RAW.json OUT.json
//     Keeps only the fields `diff` needs plus the JDK version. Raw JMH output
//     records local paths (the JVM binary), so commit only stripped files.
//
// Time is only comparable between runs on the same machine, JDK and JMH settings.
// Allocation per call (gc.alloc.rate.norm) is deterministic and is the more
// reliable regression signal.

import ba.sake.tupson.{*, given}

case class Metric(score: Double, scoreError: Double | String, scoreUnit: String) derives JsonRW
case class Result(
    benchmark: String,
    jdkVersion: String = "",
    vmVersion: String = "",
    forks: Int = 0,
    warmupIterations: Int = 0,
    measurementIterations: Int = 0,
    params: Map[String, String] = Map.empty,
    primaryMetric: Metric,
    secondaryMetrics: Map[String, Metric] = Map.empty
) derives JsonRW

def strip(in: os.Path, out: os.Path): Unit = {
  val results = os.read(in).parseJson[List[Result]].map { r =>
    r.copy(secondaryMetrics = r.secondaryMetrics.filter((k, _) => k == "gc.alloc.rate.norm"))
  }
  val json = results.toJson(spaces = 2)
  if json.contains(os.home.toString) then sys.error(s"Stripped output still contains ${os.home}")
  os.write.over(out, json + "\n", createFolders = true)
  println(s"Wrote ${results.size} results to $out")
}

case class Row(score: Double, error: Double, unit: String, alloc: Option[Double])

def load(path: os.Path): Map[(String, String), Row] =
  os.read(path).parseJson[List[Result]].map { r =>
    val name = r.benchmark.stripPrefix("ba.sake.tupson.benchmarks.")
    val params = r.params.toList.sorted.map((k, v) => s"$k=$v").mkString(",")
    val error = r.primaryMetric.scoreError match
      case d: Double => d
      case _         => 0.0 // JMH writes "NaN" when there is a single sample
    val alloc = r.secondaryMetrics.get("gc.alloc.rate.norm").map(_.score)
    (name, params) -> Row(r.primaryMetric.score, error, r.primaryMetric.scoreUnit, alloc)
  }.toMap

def pct(head: Double, base: Double): Double = if base == 0 then 0 else (head - base) / base * 100

// Flag a row when time moves more than 5% with non-overlapping error intervals,
// or when allocation moves more than 16 B and 1%.
def diff(basePath: os.Path, headPath: os.Path): Unit = {
  val base = load(basePath)
  val head = load(headPath)
  val keys = (base.keySet intersect head.keySet).toList.sorted
  val nameW = keys.map(_._1.length).maxOption.getOrElse(9) max 9
  val paramsW = keys.map(_._2.length).maxOption.getOrElse(6) max 6
  def cols(name: String, params: String) = name.padTo(nameW, ' ') + " " + params.padTo(paramsW, ' ')
  println(cols("benchmark", "params") + f" ${"base"}%10s ${"head"}%10s ${"Δtime"}%7s   ${"base B"}%9s ${"head B"}%9s ${"ΔB"}%7s")
  var flagged = 0
  for key <- keys do {
    val b = base(key)
    val h = head(key)
    val dt = pct(h.score, b.score)
    val timeMoved = math.abs(dt) > 5 && (h.score - h.error > b.score + b.error || h.score + h.error < b.score - b.error)
    val (allocCols, allocMoved) = (b.alloc, h.alloc) match
      case (Some(ba), Some(ha)) =>
        (f"$ba%9.0f $ha%9.0f ${pct(ha, ba)}%+6.0f%%", math.abs(ha - ba) > 16 && math.abs(pct(ha, ba)) > 1)
      case _ => ("", false)
    val mark = if timeMoved || allocMoved then " !" else ""
    if mark.nonEmpty then flagged += 1
    println(cols(key._1, key._2) + f" ${b.score}%10.3f ${h.score}%10.3f $dt%+6.1f%%   $allocCols$mark")
  }
  for (side, missing) <- List("base" -> (head.keySet -- base.keySet), "head" -> (base.keySet -- head.keySet)); key <- missing.toList.sorted do
    println(s"(missing in $side) ${key._1} ${key._2}")
  val unit = base.values.headOption.fold("")(_.unit)
  println(s"\nTime unit: $unit. $flagged of ${keys.size} rows flagged (!).")
}

def jmh(dir: os.Path, results: os.Path, jmhArgs: Seq[String]): Unit = {
  println(s"==> Benchmarking $dir")
  os.proc("deder", "exec", "-m", "benchmarks-jmh", "-t", "jmhRun", "--", "-prof", "gc", "-rf", "json", "-rff", results.toString, jmhArgs)
    .call(cwd = dir, stdout = os.Inherit, stderr = os.Inherit)
  // JMH leaves an empty result file when every fork fails.
  if os.size(results) < 16 then sys.error(s"No benchmark results in $results")
}

def compare(baseRef: String, extraArgs: Seq[String]): Unit = {
  val repo = os.pwd
  val jmhArgs = if extraArgs.isEmpty then Seq("ba.sake.tupson.benchmarks.") else extraArgs
  val sha = os.proc("git", "rev-parse", "--short", baseRef).call(cwd = repo).out.trim()
  val work = repo / ".worktrees" / "bench"
  val baseDir = work / s"base-$sha"
  val baseResults = work / s"base-$sha.json"
  val headResults = work / "head.json"
  os.makeDir.all(work)
  if os.exists(baseDir) then os.proc("git", "worktree", "remove", "--force", baseDir).call(cwd = repo)
  os.proc("git", "worktree", "add", "--detach", baseDir, sha).call(cwd = repo, stdout = os.Inherit)
  try jmh(baseDir, baseResults, jmhArgs)
  finally os.proc("git", "worktree", "remove", "--force", baseDir).call(cwd = repo)
  jmh(repo, headResults, jmhArgs)
  println(s"\nBase $sha vs working tree (results in $work):\n")
  diff(baseResults, headResults)
}

@main def bench(args: String*): Unit = args.toList match
  case "diff" :: base :: head :: Nil => diff(os.Path(base, os.pwd), os.Path(head, os.pwd))
  case "strip" :: in :: out :: Nil   => strip(os.Path(in, os.pwd), os.Path(out, os.pwd))
  case "compare" :: baseRef :: rest  => compare(baseRef, rest)
  case _ =>
    System.err.println("usage: bench.scala -- compare <base-ref> [jmh args...] | diff BASE.json HEAD.json | strip RAW.json OUT.json")
    sys.exit(2)
