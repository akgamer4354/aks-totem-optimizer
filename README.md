# AK's Totem Optimizer

A client-side Fabric mod for safer Totem of Undying inventory synchronization.
It observes server inventory and equipment updates, respects server corrections,
and avoids cancelling legitimate totem-related offhand actions.

## Requirements

- Minecraft 1.21.11
- Fabric Loader 0.19.3 or newer
- Fabric API 0.141.4+1.21.11
- Java 21 or newer

The server remains authoritative. Vanilla does not acknowledge every inventory
click or selected-slot update, and it does not provide a general client request
for a full inventory resynchronization. A previous server update is therefore
not a guarantee that a stack is still present. The mod does not manufacture or
restore items, and it cannot guarantee survival or prevent every ghost item.

## Local synchronization diagnostics

The mod keeps a bounded, in-memory event history for inventory synchronization
and writes `akstotemoptimizer-diagnostics/latest-report.txt` in the game launch
directory when it observes a possible selection mismatch or server inventory
correction. Reports contain event ticks, slot indexes, revisions, and action
types; they do not include server addresses, player identifiers, or item NBT.
The report is local-only and is not an anti-cheat verdict. Ordinary latency,
server corrections, and packet ordering can look like a mismatch because vanilla
does not acknowledge every inventory action.

Reproducible checks on a local or explicitly authorized server:

1. Change hotbar slots with number keys. Compare `client-observed-hotbar-slot`
   entries with any `server-observed-hotbar-slot` entries; vanilla may not send
   an explicit acknowledgement for every selection.
2. Move a totem through the offhand using ordinary inventory clicks. Expect
   `offhand-inventory-action` and server inventory/slot update events, without
   any item being moved by the diagnostic recorder.
3. To observe a server correction, use a server-side rule you control to reject
   an otherwise ordinary inventory action. A resulting mismatch may write the
   report; it is a possible correction, not proof of cheating or rejection.

Do not forge packets or bypass server protections when testing.

## Update announcements

The client checks the public GitHub latest-release endpoint once at startup. It only shows the supplied card for a newer stable release with a matching `akstotemoptimizer-...+mc1.21.11-fabric.jar` asset. Downloads are asynchronous and are checked for the expected file size, SHA-256 when GitHub provides one, the mod ID, release version, and the Minecraft `~1.21.11` dependency before being staged in `akstotemoptimizer-updates/<version>` under the game launch directory.

Fabric does not provide a safe way for a running mod to replace its own loaded JAR across operating systems. After downloading, close Minecraft, replace the installed mod JAR with the verified staged JAR, and restart. If the repository has no published latest release or no matching asset, the card stays hidden.

## Author

Created by Akg4mer. [YouTube](https://www.youtube.com/@akgamer4354Xdev) ·
[Discord](https://discord.gg/KX9FVf94fK)

Licensed under the MIT License.