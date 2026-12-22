# Doodle Search

Draw something. While the pen moves, a neural network names it, and the GPU compares it with a million doodles that people drew
for Google's Quick, Draw! game to show the closest ones. Both start over with every stroke.

It is all Java. The network is built, trained and run with [jitNN](https://github.com/beestream-ai/jitNN). The search is two
kernels in this repository, and it has no index: it looks at every doodle, in 1 ms. [TornadoVM](https://github.com/beehive-lab/TornadoVM)
compiles all of it for the GPU while the program runs, and a [Micronaut](https://micronaut.io) server puts it on a page.

![A cat, a bicycle and a star are drawn; the network names each of them after a few strokes while similar doodles appear](doodles.gif)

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

1. **Draw.** The network's five best names are on the left, the closest doodles in the middle. Those the network agrees with are green.
2. **Press CPU.** The search moves to all CPU threads: the same Java method. The network stays on the GPU.
3. **Show the code.** The search in Java, the CUDA C++ that TornadoVM made of it, and the network.

## How fast

| One search | 1.0 million doodles | 3.4 million doodles |
|---|---|---|
| RTX 4090 | 1.0 ms | 3.2 ms |
| 32 threads of an Intel Core i9-13900K | 34 ms | 114 ms |

The network takes 0.2 ms for a drawing on the same GPU. Times are for a busy GPU. A single person drawing sees a few milliseconds, because an idle GPU lowers its clock. The kernel
reads the whole library in each search, so the memory sets the speed. Both sides get the layout they like: one doodle after the
other for the CPU, interleaved in blocks of 64 for the GPU. The CPU runs plain Java, not a tuned vector version.

## How good is the network?

There are 345 names to choose from. On 34,500 doodles that were not used for training:

| | First name right | Right name among the first five |
|---|---|---|
| The network | 76% | 92% |
| For comparison: a vote among the 60 closest of a million doodles | 38% | 66% |

Many of the doodles are hard for people too: some are scribbles, and some were not finished. The network learned from finished
doodles, so its first guesses while you draw can be wild.

It is a plain convolutional network: six convolutions with batch normalisation, two linear layers, 2.5 million parameters. The
weights are in this repository, so the demo starts right away. To make them again:

```bash
jbang doodles --train                       # 3.4 million doodles, 8 epochs: about 22 minutes on an RTX 4090
DOODLES=640 EPOCHS=2 jbang doodles --train  # a smaller one in a minute: 63% and 85%
```

The result is `doodles.safetensors` in the current folder; the demo reads the one in `src/main/resources`. Training runs on
jitNN's kernels, which are Java too, not on cuDNN or PyTorch.

## Where to look

| | |
|---|---|
| [`Match`](src/main/java/demo/doodles/Match.java) | the kernels of the search: compare, and keep the best |
| [`Network`](src/main/java/demo/doodles/Network.java) | the convolutional network, in jitNN |
| [`Training`](src/main/java/demo/doodles/Training.java) | how its weights were made |
| [`Finder`](src/main/java/demo/doodles/Finder.java) | the task graph, and the same search on the CPU |
| [`Library`](src/main/java/demo/doodles/Library.java) | the doodles: download, continue, map |
| [`Sketch`](src/main/java/demo/doodles/Sketch.java) | from pen strokes to 28 x 28 dots, by the dataset's own recipe |
| [`Sockets`](src/main/java/demo/doodles/Sockets.java) | Micronaut's WebSockets: drawings in, lookalikes out |
| [`DoodleSearch`](DoodleSearch.java) | the JBang launcher, with every dependency |

`mvn test` runs the tests; those that need a GPU are skipped without an NVIDIA driver.

## Licence

The code is under the [Apache License 2.0](LICENSE). The doodles are the
[Quick, Draw! dataset](https://github.com/googlecreativelab/quickdraw-dataset) by Google, under
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). They are downloaded from Google and are not part of this repository,
except for those visible in the pictures. The network's weights were made from them.
