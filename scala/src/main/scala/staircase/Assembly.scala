package staircase

import scala.math.{Pi, pow}

/** Pure animation: where a part is, `time` seconds after the build started. */
object Assembly:
  private val Interval = 0.075
  private val Duration = 1.1

  def settlesAt(part: Part): Double = part.order * Interval + Duration

  def duration(blueprint: Blueprint): Double =
    blueprint.parts.map(settlesAt).max

  /** None until the part enters the stage. */
  def poseAt(part: Part, time: Double): Option[Pose] =
    val progress = (time - part.order * Interval) / Duration
    Option.when(progress > 0):
      val remaining = pow(1 - progress.min(1.0), 3)
      val Pose(at, yaw, pitch) = part.pose
      // Parts spiral in from outside and above.
      val swing = remaining * Pi * 0.6
      val spread = 1 + remaining * 2.5
      val turned = Vec(
        (at.x * math.cos(swing) + at.z * math.sin(swing)) * spread,
        at.y + remaining * 5,
        (at.z * math.cos(swing) - at.x * math.sin(swing)) * spread
      )
      Pose(turned, yaw + swing, pitch)
