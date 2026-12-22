# godot-scala-native-staircase

Scala 3 で書いた Godot の 3D デモです。螺旋階段が部品から組み上がり、完成すると球が物理演算で転がり落ちます。コードは Scala Native でネイティブライブラリになり、Godot が GDExtension として読み込みます。実行時に JVM は要りません。

## 動かしかた

必要なもの:

- Godot 4.6 以降(標準版。確認したのは 4.7.2)
- JDK 17 以降、sbt
- Clang/LLVM 16 以降、Boehm GC(Ubuntu なら `apt install clang lld libgc-dev`)

```sh
cd scala
sbt godotBuild
```

そのあと Godot エディタで `godot/project.godot` を開き、F5 で実行します。コードを変えたら `sbt godotBuild` をもう一度実行します。`sbt "~godotBuild"` なら、保存するたびにビルドされます。

| 操作 | 動き |
|---|---|
| Space | 球を 12 個追加する |
| R | 別の階段を建てる |
| 左ドラッグ | 視点を回す |
| ホイール | 拡大・縮小する |

## ビルドの流れ

```
scala/src/main/scala ──sbt godotBuild──▶ godot/.scala/libscala-native-gdextension.so ──▶ Godot
```

`sbt-godot-scala-native` プラグインが、Godot のクラスを継承した Scala のクラスを探して登録用コードを生成し、Scala Native と Clang でライブラリにします。登録された `Stage` は組み込みのノードと同じ扱いになり、`main.tscn` では `type="Stage"` として置かれています。

## 全体の仕組み

Godot に依存しない計算と、その結果をシーンツリーに反映する処理に分かれています。

```
Blueprint ──Part──▶ Assembly ──Pose──▶ Stage ──▶ Godot のシーンツリー
(何をどこに置くか)   (時刻 t にどこにあるか)   ▲
                                        Workshop
                                (Shape を Mesh と Shape3D に変換)
```

| ファイル | 役割 | Godot への依存 |
|---|---|---|
| `Blueprint.scala` | 段数や半径から、部品の一覧 `Vector[Part]` を計算する | なし |
| `Assembly.scala` | 部品と経過時間から、その時点の位置 `Option[Pose]` を返す | なし |
| `Workshop.scala` | `Shape` と `Finish` を、Godot のメッシュ・当たり判定・マテリアルに変換し、その参照を所有する | あり |
| `Stage.scala` | `Node3D` を継承したノード。毎フレーム上の結果をノードに適用し、球と入力を扱う | あり |

## メモリの考えかた

Scala の値は GC が回収しますが、Godot のオブジェクトは回収しません。

- ノード: `queueFree()` で解放する。親を解放すると子も解放される
- メッシュやマテリアルなどの `RefCounted`: `Gd.create` した側が参照を持つので、`unref()` で手放す。このデモでは `Workshop.own` に集め、`Stage.exitTree` でまとめて手放している

## 変更するとき

- 階段の形を変える: `Blueprint` の `tread`、`posts`、`rail`、または `Blueprint.random` の範囲
- 新しい形の部品を足す: `Shape` に case を追加し、`Workshop` の `meshOf` と `colliderOf` に対応を書く
- 組み上がる動きを変える: `Assembly.poseAt`
- 球の数や間隔を変える: エディタのインスペクタで `Stage` のプロパティを変える

## godot-scala-native 0.1.12 で使えなかったメソッド

`NodePath` や一部の配列を引数に取るメソッドは、まだラップされていません。このデモでは次のように置き換えました。

- `getNode` → `findChild`
- `ConvexPolygonShape3D.setPoints` → `Mesh.createConvexShape`
