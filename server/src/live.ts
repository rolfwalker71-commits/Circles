import type { WebSocket } from "ws";
import type { Session } from "./auth.js";

const clients = new Map<WebSocket, Session>();

export function addClient(socket: WebSocket, session: Session): void {
  clients.set(socket, session);
  let alive = true;
  const heartbeat = setInterval(() => {
    if (!alive) return socket.terminate();
    alive = false;
    socket.ping();
  }, 30_000);
  socket.on("pong", () => (alive = true));
  socket.on("close", () => {
    clearInterval(heartbeat);
    clients.delete(socket);
  });
}

export function broadcast(circleId: number, message: unknown): void {
  const data = JSON.stringify(message);
  for (const [socket, session] of clients) {
    if (session.circleId === circleId && socket.readyState === socket.OPEN) socket.send(data);
  }
}

/** Verbindungen gesperrter Geräte sofort trennen. */
export function disconnect(match: (session: Session) => boolean): void {
  for (const [socket, session] of clients) if (match(session)) socket.terminate();
}
