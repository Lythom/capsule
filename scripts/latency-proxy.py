#!/usr/bin/env python3
"""TCP proxy adding latency, between a Minecraft client and its server (scripts/multiplayer.sh).

Usage:
  latency-proxy.py <listen port> <target host:port> <delay ms> <jitter ms> [seed]

Each chunk of data read from one side is written to the other side delay ms later, plus or minus up to jitter ms
(uniform), in both directions, so a round trip takes about twice the delay. TCP keeps the order of the bytes: a chunk is
never written before the one read before it, so the jitter delays chunks that follow a slow one, as on a real link
(there is no loss and no reordering). Each connection logs, when it closes, the bytes forwarded and the delays applied
in each direction. tc netem would need privileges the test does not have.
"""
import asyncio
import random
import sys
import time


async def pipe(reader, writer, delay, jitter, rng, stats):
    queue = asyncio.Queue()
    last = 0.0

    async def send():
        while True:
            item = await queue.get()
            if item is None:
                break
            at, data = item
            wait = at - time.monotonic()
            if wait > 0:
                await asyncio.sleep(wait)
            writer.write(data)
            await writer.drain()
        writer.close()

    sender = asyncio.create_task(send())
    try:
        while True:
            data = await reader.read(65536)
            if not data:
                break
            now = time.monotonic()
            at = max(now + (delay + rng.uniform(-jitter, jitter)) / 1000, last)
            last = at
            stats['bytes'] += len(data)
            stats['chunks'] += 1
            stats['delays'].append((at - now) * 1000)
            await queue.put((at, data))
    except (ConnectionError, OSError):
        pass
    await queue.put(None)
    try:
        await sender
    except (ConnectionError, OSError):
        pass


def summary(name, stats):
    delays = sorted(stats['delays']) or [0]
    return (f"{name}: {stats['bytes']} bytes in {stats['chunks']} chunks, delay min {delays[0]:.0f} "
            f"median {delays[len(delays) // 2]:.0f} max {delays[-1]:.0f} ms")


async def main():
    port, target, delay, jitter = int(sys.argv[1]), sys.argv[2], float(sys.argv[3]), float(sys.argv[4])
    rng = random.Random(int(sys.argv[5]) if len(sys.argv) > 5 else 0)
    host, target_port = target.rsplit(':', 1)

    async def handle(client_reader, client_writer):
        server_reader, server_writer = await asyncio.open_connection(host, int(target_port))
        up = {'bytes': 0, 'chunks': 0, 'delays': []}
        down = {'bytes': 0, 'chunks': 0, 'delays': []}
        print(f"connection from {client_writer.get_extra_info('peername')}", flush=True)
        await asyncio.gather(pipe(client_reader, server_writer, delay, jitter, rng, up),
                             pipe(server_reader, client_writer, delay, jitter, rng, down))
        print(f"closed: {summary('client to server', up)}; {summary('server to client', down)}", flush=True)

    server = await asyncio.start_server(handle, '127.0.0.1', port)
    print(f"listening on {port}, forwarding to {target} with {delay:.0f} ± {jitter:.0f} ms each way", flush=True)
    async with server:
        await server.serve_forever()


if __name__ == '__main__':
    asyncio.run(main())
