package staircase

import gdext.api.Gd
import gdext.builtin.{Color, Vector3}
import gdext.classes.*

import scala.collection.mutable

/** Turns blueprint values into Godot resources and nodes. Equal shapes share one mesh.
  *
  * Godot resources are reference counted and invisible to the Scala GC, so the workshop
  * owns everything it creates until `close` is called.
  */
final class Workshop extends AutoCloseable:
  private val owned = mutable.ArrayBuffer.empty[RefCounted]
  private val meshes = mutable.Map.empty[Shape, Mesh]
  private val colliders = mutable.Map.empty[Shape, Shape3D]
  private val finishes = Finish.values.map(f => f -> materialOf(f)).toMap

  def own[A <: RefCounted](resource: A): A =
    owned += resource
    resource

  override def close(): Unit =
    owned.foreach(_.unref())
    owned.clear()

  def meshNode(part: Part): MeshInstance3D =
    val node = Gd.create[MeshInstance3D]()
    node.setMesh(meshFor(part.shape))
    node.setMaterialOverride(finishes(part.finish))
    node

  def colliderNode(part: Part): StaticBody3D =
    val body = Gd.create[StaticBody3D]()
    val shape = Gd.create[CollisionShape3D](Some(body))
    shape.setShape(colliders.getOrElseUpdate(part.shape, colliderOf(part.shape)))
    body

  private def meshFor(shape: Shape): Mesh = meshes.getOrElseUpdate(shape, meshOf(shape))

  private def meshOf(shape: Shape): Mesh = shape match
    case Shape.Cylinder(radius, height) =>
      val mesh = own(Gd.create[CylinderMesh]())
      mesh.setTopRadius(radius)
      mesh.setBottomRadius(radius)
      mesh.setHeight(height)
      mesh.setRadialSegments(if radius < 0.1 then 10 else 48)
      mesh
    case Shape.Box(w, h, d) =>
      val mesh = own(Gd.create[BoxMesh]())
      mesh.setSize(vector(Vec(w, h, d)))
      mesh
    case wedge: Shape.Wedge => wedgeMesh(wedge)

  private def colliderOf(shape: Shape): Shape3D = shape match
    case Shape.Cylinder(radius, height) =>
      val s = own(Gd.create[CylinderShape3D]())
      s.setRadius(radius)
      s.setHeight(height)
      s
    case Shape.Box(w, h, d) =>
      val s = own(Gd.create[BoxShape3D]())
      s.setSize(vector(Vec(w, h, d)))
      s
    // ConvexPolygonShape3D.setPoints is not wrapped by the binding, so derive it from the mesh.
    case wedge: Shape.Wedge => own(meshFor(wedge).createConvexShape())

  /** Outline as (top, bottom) pairs, going around the sector once. */
  private def wedgeOutline(w: Shape.Wedge): Vector[(Vector3, Vector3)] =
    val segments = 6
    val angles = (0 to segments).toVector.map(i => w.angle * (i.toDouble / segments - 0.5))
    val outline = angles.map(a => (a, w.outer)) ++ angles.reverse.map(a => (a, w.inner))
    outline.map: (angle, radius) =>
      (vector(Vec.polar(angle, radius, 0)), vector(Vec.polar(angle, radius, -w.thickness)))

  private def wedgeMesh(w: Shape.Wedge): Mesh =
    val outline = wedgeOutline(w)
    val n = outline.size
    val tool = Gd.create[SurfaceTool]()
    tool.begin(Mesh.PrimitiveType.Triangles)
    // Without smoothing groups every face keeps its own normal.
    tool.setSmoothGroup(-1)
    def triangle(a: Vector3, b: Vector3, c: Vector3): Unit =
      tool.addVertex(a)
      tool.addVertex(b)
      tool.addVertex(c)
    for i <- 0 until n / 2 - 1 do
      val (oa, ua) = outline(i)
      val (ob, ub) = outline(i + 1)
      val (ic, uc) = outline(n - 2 - i)
      val (id, ud) = outline(n - 1 - i)
      triangle(oa, id, ob); triangle(ob, id, ic)
      triangle(ua, ub, ud); triangle(ub, uc, ud)
    for i <- 0 until n do
      val (ta, ba) = outline(i)
      val (tb, bb) = outline((i + 1) % n)
      triangle(ta, tb, ba); triangle(tb, bb, ba)
    tool.generateNormals()
    val mesh = own(tool.commit())
    tool.unref()
    mesh

  private def materialOf(finish: Finish): StandardMaterial3D = finish match
    case Finish.Oak     => material(Color(0.62f, 0.40f, 0.22f), roughness = 0.55)
    case Finish.Plaster => material(Color(0.90f, 0.87f, 0.82f), roughness = 0.9)
    case Finish.Brass   => material(Color(0.86f, 0.66f, 0.34f), roughness = 0.3, metallic = 0.85)

  def material(color: Color, roughness: Double, metallic: Double = 0): StandardMaterial3D =
    val m = own(Gd.create[StandardMaterial3D]())
    m.setAlbedo(color)
    m.setRoughness(roughness)
    m.setMetallic(metallic)
    m

def vector(v: Vec): Vector3 = Vector3(v.x.toFloat, v.y.toFloat, v.z.toFloat)
