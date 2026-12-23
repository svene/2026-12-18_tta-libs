package io.github.svene.tta.fanout.postgres;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A TCP proxy whose open connections can fall silent: nothing passes any more, and nobody closes or resets anything, as
 * when a firewall forgets a connection. New connections work.
 */
class SilentProxy implements AutoCloseable {

	private static class Link {
		final Socket client;
		final Socket server;
		volatile boolean silent;

		Link(Socket client, Socket server) {
			this.client = client;
			this.server = server;
		}
	}

	private final ServerSocket listening = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
	private final List<Link> links = new CopyOnWriteArrayList<>();

	SilentProxy(String host, int port) throws IOException {
		Thread.ofVirtual().start(() -> {
			while (true) {
				try {
					Socket client = listening.accept();
					Link link = new Link(client, new Socket(host, port));
					links.add(link);
					Thread.ofVirtual().start(() -> copy(link, link.client, link.server));
					Thread.ofVirtual().start(() -> copy(link, link.server, link.client));
				} catch (IOException closed) {
					return;
				}
			}
		});
	}

	int port() {
		return listening.getLocalPort();
	}

	void silenceOpenConnections() {
		links.forEach(link -> link.silent = true);
	}

	private static void copy(Link link, Socket from, Socket to) {
		byte[] buffer = new byte[8192];
		try {
			InputStream in = from.getInputStream();
			OutputStream out = to.getOutputStream();
			for (int n; (n = in.read(buffer)) >= 0; ) {
				if (!link.silent) out.write(buffer, 0, n);
			}
			if (!link.silent) to.close();
		} catch (IOException closed) {
			// the other end is gone
		}
	}

	@Override
	public void close() throws IOException {
		listening.close();
		for (Link link : links) {
			link.client.close();
			link.server.close();
		}
	}
}
