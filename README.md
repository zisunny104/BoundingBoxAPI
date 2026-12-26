# BoundingBoxAPI

用結構方塊的邊界框，把一個方塊範圍畫給某位玩家看的 Nukkit 插件。**沒有任何指令，自己也不做任何事**，只提供方法給其他插件呼叫。

## 需求

| 項目 | 內容 |
| --- | --- |
| 伺服器 | Nukkit 核心 |
| Java | 版本見 `pom.xml` |
| 前置插件 | 無 |
| 其他函式庫 | 無 |

## 方法

| 方法 | 說明 |
| --- | --- |
| `showBox(Player, Level, x1, y1, z1, x2, y2, z2, String tag, int seconds)` | 對這位玩家顯示兩個角（順序不拘，都含在內）之間的範圍。同一個 `tag` 會取代原本的框；`seconds` 為 0 或更小時用設定的預設秒數 |
| `clearBox(Player, String tag)` | 移除這位玩家的一個框 |
| `clearAllBoxes(Player)` | 移除這位玩家的全部框 |
| `boxTags(Player)` | 這位玩家目前看到的框的 `tag` 清單 |

玩家不在線或不在給定的世界時，`showBox` 什麼都不做。

## 其他插件怎麼取得

```java
Plugin api = getServer().getPluginManager().getPlugin("BoundingBoxAPI");
```

所有方法都只用基本型別與 Nukkit 的 `Player`、`Level`、`String`，所以不必在編譯時依賴本插件，可以用反射呼叫（找不到插件時就略過，功能照常運作）：

```java
Method show = api.getClass().getMethod("showBox", Player.class, Level.class,
        int.class, int.class, int.class, int.class, int.class, int.class, String.class, int.class);
show.invoke(api, player, level, x1, y1, z1, x2, y2, z2, "my-tag", 0);
```

## 設定 config.yml

| key | 預設 | 說明 |
| --- | --- | --- |
| `default-seconds` | `30` | 呼叫時沒有指定秒數的話，框顯示多久；0 表示一直顯示，直到被移除、玩家換世界或離線 |
| `max-boxes-per-player` | `4` | 每位玩家同時最多幾個框，超過時最舊的先消失 |

## 運作方式

客戶端的結構方塊會自己從方塊實體畫出邊界框。本插件只對這一位玩家送封包，假裝世界最底層有一個結構方塊，再用它的偏移與大小把框帶到要顯示的範圍。方塊放在最靠近玩家的那一欄底下，那一欄已被另一個顯示中的框使用時，往旁邊多移一欄。移除時再把真正的方塊送回去。**世界本身從不改動**，其他玩家也看不到。

## 限制

- 框的顏色由客戶端決定，固定是白色，無法更改。
- 每個框要用掉最底層的一個隱藏方塊。
- 玩家離線或換世界時，框就消失（不會跟著帶到新世界）。
- 方塊資料只在顯示的那個世界有效，所以只能在玩家所在的世界顯示。

## 授權

以 [GNU Lesser General Public License v3.0](COPYING.LESSER) 授權（附加於 [GPL v3.0](COPYING)）。

Copyright © 2026 zisunny104。
