# Vivecraft RTM Seat Patch (1.7.10)

Vivecraft（VRクラフト）1.7.10 と **RTM / KaizPatchX**（鉄道・車両MOD）の互換パッチMODです。
VR で RTM の乗り物（列車など）に乗ったときの視点まわりの不具合を直します。**クライアント専用**で、
これ単体では何もしません（Vivecraft で RTM の乗り物に乗ったときだけ動作します）。

## 直す不具合

1. **車両中心へのワープ** — RTM の乗り物に乗ると、VR の視点が運転席（座席）ではなく車両Entityの
   中心にワープしてしまうのを、座席に合わせて補正します。
2. **カーブでの追従遅れ** — 座席は車両中心から前方に大きく離れているためカーブで円弧を描きますが、
   標準の直線補間では弦をなぞって内側にずれます。座席を円弧上に再構築して追従遅れを解消します。
3. **高運転台で目線が合わない** — E259 のように座席Yが高い車両で、座ったときの目線の高さを
   実際の座席に合わせます。
4. **正面（進行方向）への視界追従** — カーブで列車が向きを変えるのに合わせて VR の視界も
   進行方向へ追従させます。

## 仕組み

Vivecraft 側へのアクセスはすべて**リフレクション**で行うため、ビルドに Vivecraft も RTM も不要です
（Forge のみ）。Vivecraft 非導入環境では自動的に無効化されます（害なし）。乗り物の標準 Entity
フィールドだけから座席のワールド座標と向きを再構築するので、RTM の内部実装には依存しません。

## 導入

1. Forge 1.7.10、Vivecraft 1.7.10、RTM / KaizPatchX を導入済みの `mods` フォルダに
2. `VivecraftRTMSeatPatch-1.0.0.jar` を入れるだけ

## ビルド

JDK 8 が必要です。

```bash
# macOS / Linux
JAVA_HOME=/path/to/jdk8 ./gradlew build
```

```bat
:: Windows
set JAVA_HOME=C:\path\to\jdk8
gradlew build
```

成果物は `build/libs/VivecraftRTMSeatPatch-1.0.0.jar` に出力されます。

## クレジット

- Vivecraft / minecrift — jrbudda
- KaizPatchX — Kai-Z-JP
- RTM (RealTrainMod) / NGTLib — ngt5479
