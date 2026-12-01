# Wire Mod

Видимые сигнальные провода для Minecraft 1.21.1 / NeoForge 21.1 в стиле Create: провод от грани любого блока к грани любого другого, без блоков-коннекторов. Работает со схематиками Create и кораблями Sable / Create Aeronautics; есть сигнальный кабель на верёвке, печатная машинка (клавиатура и мышь) и приёмник геймпада.

Описание для CurseForge — [CURSEFORGE.md](CURSEFORGE.md), изменения — [CHANGELOG.md](CHANGELOG.md), устройство и правила — [CLAUDE.md](CLAUDE.md).

## Сборка
```
./gradlew build          # build/libs/wiremod-<версия>.jar
./gradlew runClient      # положите Create, Sable и Create Aeronautics в run/mods
```
Java 21, ModDevGradle 2.0.80, NeoForge 21.1.228.

## Лицензия
MIT (см. LICENSE). В jar вложена библиотека Sable Companion (MIT, RyanHCode).
