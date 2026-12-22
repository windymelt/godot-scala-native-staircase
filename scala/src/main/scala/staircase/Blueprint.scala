package staircase

import scala.math.{Pi, atan2, cos, hypot, sin}
import scala.util.Random

// Pure description of a spiral staircase. Nothing in this file depends on Godot.

final case class Vec(x: Double, y: Double, z: Double):
  def +(o: Vec): Vec = Vec(x + o.x, y + o.y, z + o.z)
  def *(k: Double): Vec = Vec(x * k, y * k, z * k)

object Vec:
  /** Matches Godot's yaw: rotating +X around Y by `angle` gives this point. */
  def polar(angle: Double, radius: Double, y: Double): Vec =
    Vec(cos(angle) * radius, y, -sin(angle) * radius)

enum Finish:
  case Oak, Plaster, Brass

enum Shape:
  case Cylinder(radius: Double, height: Double)
  case Box(width: Double, height: Double, depth: Double)
  /** Annular sector centered on +X. `angle` is the full opening angle. */
  case Wedge(inner: Double, outer: Double, angle: Double, thickness: Double)

/** Yaw is applied around Y, pitch around the local X axis. */
final case class Pose(at: Vec, yaw: Double = 0, pitch: Double = 0)

/** `order` decides when the part is assembled, starting from 0. */
final case class Part(shape: Shape, finish: Finish, pose: Pose, order: Int)

final case class Blueprint(
    steps: Int,
    stepsPerTurn: Int,
    rise: Double,
    radius: Double,
    clockwise: Boolean
):
  import Blueprint.*

  private val stepAngle = 2 * Pi / stepsPerTurn
  private val hand = if clockwise then -1.0 else 1.0
  private val rimRadius = radius - 0.06

  val height: Double = steps * rise

  private def angleOf(step: Double): Double = hand * step * stepAngle
  private def heightOf(step: Double): Double = (step + 1) * rise

  private val column = Part(
    Shape.Cylinder(ColumnRadius, height + 1.0),
    Finish.Plaster,
    Pose(Vec(0, (height + 1.0) / 2, 0)),
    order = 0
  )

  // Each tread leans slightly downhill so that balls keep rolling.
  private def tread(i: Int) = Part(
    Shape.Wedge(ColumnRadius - 0.03, radius, stepAngle * 1.12, 0.08),
    Finish.Oak,
    Pose(Vec(0, heightOf(i), 0), angleOf(i), hand * Lean),
    order = i
  )

  // Posts are closer together than a ball's diameter.
  private val postsPerStep = math.ceil(stepAngle * rimRadius / (BallRadius * 1.7)).toInt

  private def posts(i: Int) =
    for k <- 0 until postsPerStep yield
      val step = i + (k + 0.5) / postsPerStep - 0.5
      Part(
        Shape.Cylinder(0.018, RailHeight + 0.1),
        Finish.Brass,
        Pose(Vec.polar(angleOf(step), rimRadius, heightOf(step) + (RailHeight - 0.1) / 2)),
        order = i + 4
      )

  private def rail(i: Int) =
    val run = 2 * rimRadius * sin(stepAngle / 2)
    Part(
      Shape.Box(0.06, 0.05, hypot(run, rise) * 1.02),
      Finish.Oak,
      Pose(
        Vec.polar(angleOf(i), rimRadius * cos(stepAngle / 2), heightOf(i) + RailHeight),
        angleOf(i),
        hand * atan2(rise, run)
      ),
      order = i + 8
    )

  val parts: Vector[Part] =
    column +: (for
      i <- (0 until steps).toVector
      part <- tread(i) +: posts(i) :+ rail(i)
    yield part)

  /** Where a ball is released, and the velocity that sends it downhill. */
  def release(rng: Random): (Vec, Vec) =
    val top = angleOf(steps - 1)
    val r = radius * (0.5 + 0.25 * rng.nextDouble())
    val downhill = Vec(sin(top), 0, cos(top)) * hand
    (Vec.polar(top, r, heightOf(steps - 1) + 0.6), downhill * 1.2)

object Blueprint:
  val ColumnRadius = 0.32
  val RailHeight = 0.75
  val BallRadius = 0.17
  private val Lean = 0.15

  def random(rng: Random): Blueprint =
    val stepsPerTurn = rng.between(15, 22)
    Blueprint(
      steps = (stepsPerTurn * rng.between(2.0, 2.8)).toInt,
      stepsPerTurn = stepsPerTurn,
      rise = 3.0 / stepsPerTurn,
      radius = rng.between(1.9, 2.6),
      clockwise = rng.nextBoolean()
    )
