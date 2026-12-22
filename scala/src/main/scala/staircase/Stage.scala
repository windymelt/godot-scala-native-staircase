package staircase

import gdext.api.{Gd, KeyState}
import gdext.builtin.{Color, Vector3}
import gdext.classes.*

import scala.collection.mutable
import scala.util.Random

/** The only class Godot knows about: it applies the pure descriptions to the scene tree. */
final class Stage(
    var seed: Int = 7,
    var maxBalls: Int = 140,
    var secondsPerBall: Double = 0.22,
    /** Switches to another staircase automatically. 0 disables it. */
    var rebuildEvery: Double = 0
) extends Node3D:
  private lazy val rng = Random(seed)
  private var workshop: Workshop = null

  private var blueprint: Blueprint = null
  private var building: Node3D = null
  private var time = 0.0
  private var moving = Vector.empty[(Part, MeshInstance3D)]

  private val balls = mutable.Queue.empty[RigidBody3D]
  private var untilNextBall = 0.0
  /** Extra balls requested by the player, released one at a time so they do not overlap. */
  private var burst = 0

  private var camera: Camera3D = null
  private var orbit = 0.6
  private var elevation = 0.32
  private var distance = 14.0
  private var focusHeight = 3.0

  private var ballMesh: SphereMesh = null
  private var ballCollider: SphereShape3D = null
  private var ballSurface: PhysicsMaterial = null
  private var ballPaints = Vector.empty[StandardMaterial3D]

  override def ready(): Unit =
    workshop = Workshop()
    prepareBalls()
    camera = findChild("Camera").cast[Camera3D]
    rebuild()

  override def exitTree(): Unit =
    if workshop != null then workshop.close()

  override def process(delta: Double): Unit =
    time += delta
    assemble()
    if !dragging then orbit += delta * 0.16
    placeCamera(delta)
    if rebuildEvery > 0 && time > rebuildEvery then rebuild()

  override def physicsProcess(delta: Double): Unit =
    if moving.isEmpty then
      untilNextBall -= delta
      if untilNextBall <= 0 then
        untilNextBall = if burst > 0 then secondsPerBall / 3 else secondsPerBall
        burst = (burst - 1).max(0)
        dropBall()

  override def unhandledInput(event: InputEvent): Unit =
    if event.isKey(Key.Space, KeyState.JustPressed) then burst += 12
    else if event.isKey(Key.R, KeyState.JustPressed) then rebuild()
    else if event.isMouseButton(MouseButton.WheelUp, KeyState.Pressed) then
      distance = (distance * 0.93).max(4)
    else if event.isMouseButton(MouseButton.WheelDown, KeyState.Pressed) then
      distance = (distance * 1.07).min(30)
    else if dragging then
      event.cast[InputEventMouseMotion] match
        case null => ()
        case motion =>
          orbit -= motion.getRelative().x * 0.006
          elevation = (elevation + motion.getRelative().y * 0.004).max(0.03).min(1.35)

  private def dragging: Boolean = Input.isMouseButtonPressed(MouseButton.Left)

  private def prepareBalls(): Unit =
    ballMesh = workshop.own(Gd.create[SphereMesh]())
    ballMesh.setRadius(Blueprint.BallRadius)
    ballMesh.setHeight(Blueprint.BallRadius * 2)
    ballCollider = workshop.own(Gd.create[SphereShape3D]())
    ballCollider.setRadius(Blueprint.BallRadius)
    ballSurface = workshop.own(Gd.create[PhysicsMaterial]())
    ballSurface.setBounce(0.35)
    ballSurface.setFriction(0.4)
    ballPaints = Vector(
      Color(0.80f, 0.16f, 0.12f),
      Color(0.93f, 0.62f, 0.13f),
      Color(0.10f, 0.36f, 0.42f),
      Color(0.94f, 0.92f, 0.86f)
    ).map(workshop.material(_, roughness = 0.25))

  private def rebuild(): Unit =
    if building != null then building.queueFree()
    balls.foreach(_.queueFree())
    balls.clear()
    blueprint = Blueprint.random(rng)
    building = Gd.create[Node3D](Some(this))
    time = 0
    burst = 0
    moving = blueprint.parts.map: part =>
      val node = workshop.meshNode(part)
      node.setVisible(false)
      building.addChild(node)
      part -> node

  /** Moves the parts still in flight. A part becomes solid once it settles. */
  private def assemble(): Unit =
    if moving.nonEmpty then
      for
        (part, node) <- moving
        pose <- Assembly.poseAt(part, time)
      do
        node.setVisible(true)
        place(node, pose)
      val (settled, rest) = moving.partition((part, _) => time >= Assembly.settlesAt(part))
      for (part, _) <- settled do
        val body = workshop.colliderNode(part)
        building.addChild(body)
        place(body, part.pose)
      moving = rest

  private def dropBall(): Unit =
    val (at, velocity) = blueprint.release(rng)
    val ball = Gd.create[RigidBody3D]()
    val mesh = Gd.create[MeshInstance3D](Some(ball))
    mesh.setMesh(ballMesh)
    mesh.setMaterialOverride(ballPaints(rng.nextInt(ballPaints.size)))
    val collider = Gd.create[CollisionShape3D](Some(ball))
    collider.setShape(ballCollider)
    ball.setPhysicsMaterialOverride(ballSurface)
    ball.setPosition(vector(at))
    ball.setLinearVelocity(vector(velocity))
    addChild(ball)
    balls.enqueue(ball)
    if balls.size > maxBalls then balls.dequeue().queueFree()

  private def placeCamera(delta: Double): Unit =
    focusHeight += ((blueprint.height + 1) / 2 - focusHeight) * (delta * 2).min(1.0)
    val focus = Vec(0, focusHeight, 0)
    val eye = focus + Vec.polar(orbit, distance * math.cos(elevation), distance * math.sin(elevation))
    camera.lookAtFromPosition(vector(eye), vector(focus))

  private def place(node: Node3D, pose: Pose): Unit =
    node.setPosition(vector(pose.at))
    node.setRotation(vector(Vec(pose.pitch, pose.yaw, 0)))
