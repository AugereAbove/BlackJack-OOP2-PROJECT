testtest
test new

## build and run

use a JDK (Java 17 through 25), not just a Java runtime. build with `./gradlew classes` (windows: `gradlew.bat classes`).

in separate terminals, start the server and client:

```
java -cp build/classes/java/main server.BlackjackServer
java -cp build/classes/java/main client.BlackjackClient
java -cp build/classes/java/main gui.BlackjackGui
```

the server uses port 5055 by default. pass a port to the server and a host and port to the client to change it. enter `START`, `HIT`, `STAND`, `STATS`, or `QUIT` in the client. statistics are saved in `.blackjack-stats.properties` in the server user's home directory.

## tests

run `./gradlew test` (windows: `gradlew.bat test`).

multiple clients can connect at once; each has its own game, with shared server statistics.

Multiplayer table preview: java -cp build/classes/java/main gui.BlackjackGui localhost 5055 table. Joins a seat and displays shared hands using refresh; GUI play controls are still being integrated.
