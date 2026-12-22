# Doodle Search

Draw something. While the pen moves, the GPU compares it with a million doodles that people drew for Google's Quick, Draw!
game, and the closest ones fill the page. There is no index and no neural network: every search looks at every doodle, in 1 ms.

It is all Java: a [Micronaut](https://micronaut.io) server and two kernels that [TornadoVM](https://github.com/beehive-lab/TornadoVM)
compiles for the GPU while the program runs.

![Doodle Search in the browser: a drawn cat, and the doodles that look most like it](screenshot.png)

## Run it

With [JBang](https://www.jbang.dev), without cloning anything:

```bash
jbang doodles@mikepapadim/doodle-search
```

Or from a clone:

```bash
git clone https://github.com/mikepapadim/doodle-search && cd doodle-search
jbang doodles
```

Then open http://localhost:8086. The first start downloads 800 MB of doodles to `~/.cache/doodle-search`; if it is interrupted,
the next start continues. TornadoVM and everything else comes from Maven Central; there is no SDK to install.

You need Linux x86-64, an NVIDIA GPU with 2 GB of free memory and its driver, and the CUDA toolkit 12.6 or newer. JBang
fetches JDK 25 if you do not have it.

| Setting | Default | |
|---|---|---|
| `DOODLES` | 3000 | doodles from each of the 345 categories. `DOODLES=10000` searches 3.4 million: 2.7 GB on disk and on the GPU |
| `DOODLES_FOLDER` | `~/.cache/doodle-search` | where they are kept |
| `GPU_MEMORY` | 6GB | the most that TornadoVM may use |
| `PORT` | 8086 | the server listens on localhost only |

## Try

1. **Draw.** The page changes with every stroke. The names of the 60 closest doodles vote on what it is.
2. **Press CPU.** The same Java method on all CPU threads.
3. **Show the kernel.** The Java, and the CUDA C++ that TornadoVM made of it.

## How fast

| One search | 1.0 million doodles | 3.4 million doodles |
|---|---|---|
| RTX 4090 | 1.0 ms | 3.2 ms |
| 32 threads of an Intel Core i9-13900K | 34 ms | 114 ms |

Times are for a busy GPU. A single person drawing sees a few milliseconds, because an idle GPU lowers its clock. The kernel
reads the whole library in each search, so the memory sets the speed. Both sides get the layout they like: one doodle after the
other for the CPU, interleaved in blocks of 64 for the GPU. The CPU runs plain Java, not a tuned vector version.

## How good are the guesses?

Good enough to play, not a classifier. On 5,960 doodles that are not in the library, the first guess is right for 38%, and the
right name is among the five shown for 65%. With 3.4 million doodles it is 42% and 69%. There are 345 names to choose from, and
many of the doodles are hard for people too. Simple, typical drawings work best: a cat, a bicycle, a star.

## Where to look

| | |
|---|---|
| [`Match`](src/main/java/demo/doodles/Match.java) | the kernels: compare, and keep the best |
| [`Finder`](src/main/java/demo/doodles/Finder.java) | the task graph, and the same search on the CPU |
| [`Library`](src/main/java/demo/doodles/Library.java) | the doodles: download, continue, map |
| [`Sketch`](src/main/java/demo/doodles/Sketch.java) | from pen strokes to 28 x 28 dots, by the dataset's own recipe |
| [`Sockets`](src/main/java/demo/doodles/Sockets.java) | Micronaut's WebSockets: drawings in, lookalikes out |
| [`DoodleSearch`](DoodleSearch.java) | the JBang launcher, with every dependency |

`mvn test` runs the tests; the one that compares GPU and CPU is skipped without an NVIDIA driver.

## Licence

The code is under the [Apache License 2.0](LICENSE). The doodles are the
[Quick, Draw! dataset](https://github.com/googlecreativelab/quickdraw-dataset) by Google, under
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). They are downloaded from Google and are not part of this repository,
except for those visible in the screenshot.
