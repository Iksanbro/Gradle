# Wire Mod — правила и устройство

## Правила проекта
- **Minecraft:** 1.21.1
- **NeoForge:** 21.1.x (сборка против 21.1.228)
- **Java:** 21
- **Сборка:** ModDevGradle 2.0.80 (`net.neoforged.moddev`), Gradle 8.10.2
- **Не использовать API старых версий** Minecraft/NeoForge/Forge. Если не уверен, что API есть в 1.21.1 / NeoForge 21.1.x, сначала проверь по исходникам (`./gradlew createMinecraftArtifacts`, `build/moddev/artifacts/neoforge-*-sources.jar`).
- Ассеты Create, Create Aeronautics (Simulated) и Drive-By-Sable — All Rights Reserved: **не копировать их PNG/JSON в мод**. Модели могут ссылаться на текстуры Create (`create:block/...`): Create — обязательная зависимость.

## Важно: происхождение кода
Исходники восстановлены декомпиляцией (Vineflower) jar 1.1 после потери рабочей копии, с разрешения автора. Поэтому в коде нет исходных комментариев, а часть констант встроена числами. Декомпилятор дал две ошибки, они исправлены: каст `(Level) (Object) this` в `LevelMixin` и тип тикера в `ConsoleBlock.getTicker`.

## Зависимости
- `create` 6.0.x — обязательная (compileOnly slim; `WireNodeEntity` реализует `SpecialEntityItemRequirement`).
- `sable` 2.x — необязательная (compileOnly; миксин `@Pseudo` на `SubLevelAssemblyHelper#moveBlocks`).
- `simulated` (внутри Create Aeronautics) 1.3.x — необязательная (compileOnly; сигнальный кабель на верёвке, лазеры).
- `sablecompanion` 1.6.0 — вкладывается в jar (jarJar).

## Устройство (src/main/java/dev/wiremod)
- `content/WireNodeEntity` — разъём: крошечная сущность на грани блока. Хост и грань вычисляются из позиции. Хитбокс 0,125 × 0,02, `getPickRadius` 0,07 (1.2).
- `content/WireLink` — связь: смещение до цели, грань, `pairId`, цвет, маршрут (1/32 блока), `laid`, `rope`, `channel` (клавиша прибора ввода, −1 у обычного провода).
- `network/WireNetwork` — тик сети, `connect`, `breakNode`, перенос Sable (`moveWithBlocks`, `moveConsoleSessions`), `pushConsole` (мгновенная отдача каналов приборов ввода).
- `network/WireIndex`, `WireSignals`, `mixin/BlockStateBaseMixin` — подмешивание выхода провода в `getSignal`.
- `network/WireRouter` — прокладка «по блокам» (A*), `PLUG_DEPTH` = 0,75/16 — откуда начинается провод.
- `client/WireRenderer` — вся отрисовка проводов и штекеров (`PLUG_HALF` 1/16, `PIN_HALF` 1/32 — уменьшены в 1.2).
- `content/ConsoleBlock` (+ `TypewriterBlock`, `GamepadReceiverBlock`), `ConsoleBlockEntity`, `client/ConsoleClient`, `client/GamepadInput`, `content/KeyNames`, `network/WirePayloads` — печатная машинка (клавиатура и мышь) и приёмник геймпада.
- `mixin/client/KeyboardHandlerMixin`, `MouseHandlerMixin` — перехват только подключённых каналов во время печати.
- Открытый экран (инвентарь, чат, экран другого мода, например монитор камер radar_fcs) **приостанавливает** печать, а не завершает её: `ConsoleClient.onClientTick` вызывает `releaseAll()`, перехват выключен через `capturing()`. `stop(true)` — только при смерти игрока, по Esc и по расстоянию. `onClientTickPre` снимает с игры клавиши с проводом после `KeyMapping.setAll` (закрытие экрана, возврат фокуса).
- `content/SignalCableItem`, `compat/SimulatedCompat`, `SimulatedImpl` — кабель на верёвке Simulated.

## Ассеты
- Модели машинки и приёмника — элементы с текстурами Create (`brass_casing`, `andesite_casing`, `brass_block`, `belt`, `dark_metal_block`, `redstone_antenna[_powered]`) и своими (`typewriter_keys[_powered]`, `typewriter_paper`, `gamepad_receiver_pad`). `render_type: minecraft:cutout` нужен для антенны.
- Предметы 16×16 в палитрах Create.
- Исходники ассетов и скрипты-генераторы: `../releases/assets-src/` (там же изометрический рендерер моделей `mrender.py` для превью без запуска игры).

## Проверка
`./gradlew build`; в игре — `./gradlew runClient` с Create, Sable и Create Aeronautics в `run/mods` (не в git).
