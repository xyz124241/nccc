# NeptunCore (ein Plugin, ein Quellcode)

Baut **eine** JAR: `target/NeptunCore.jar` (GitHub: Actions -> Build NeptunCore -> Artifacts).

Module (alle in `plugins/NeptunCore/config.yml` ein-/ausschaltbar, Neustart noetig):
neptun (Spawn/Homes/RTP), worth, ah, trade, social, unknownkiller, minisk, chatitem,
messages (/nm), whitelist (/ncw), access, book, chat, crates, guard, tab, simpleverse, worlds.

Hinweise
- `worlds` ist standardmaessig AUS (ueberschneidet sich mit `simpleverse`).
- Bei doppelten Befehlen (/spawn, /lobby, /setspawn) gewinnt das Modul, das zuerst startet:
  neptun -> simpleverse -> worlds.
- Daten alter Einzel-Plugins (plugins/NeptunAccess usw.) werden beim ersten Start automatisch kopiert.
- Alte Einzel-JARs (NeptunAccess, NeptunBook, NeptunChat, NeptunCrates, NeptunGuard, NeptunTab,
  NeptunWorlds, SimpleVerse, NeptuneMessages, NeptuneCommandWhitelist) muessen entfernt werden.

## Neu (Welten, Tab, Extras)
- **Clans** (/clan) und **Pets** (/np) sind jetzt Module in NeptunCore (config.yml -> modules). NeptunExtras wird nicht mehr gebraucht.
- **Tab** (plugins/NeptunCore/tab/config.yml): Gruppen (LuckPerms), Prefix + Sortierung in der Tab-Liste, Header/Footer und Sidebar pro Gruppe und pro Welt.
- **SimpleVerse Welt-Ordner** (plugins/NeptunCore/simpleverse/worlds/<name>/): Welt-Ordner dort ablegen, `/mv scan`, danach `/sv <name>`.
  `<name>_nether` und `<name>_end` gehoeren automatisch zu `<name>` (gleicher Chat, Inventar, Op, Gamemode).
