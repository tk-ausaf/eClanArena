import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { API_BASE, api, isApiError } from './client';
import type { Notification } from './types';

/** GET /me/notifications/stream (Server-Sent Events) */
const STREAM_URL = `${API_BASE}/me/notifications/stream`;
/** After this many failed connections in a row the badge falls back to polling (the stream keeps retrying). */
const FALLBACK_AFTER = 3;
const MAX_BACKOFF_MS = 5 * 60_000;

interface UnreadEvent {
  unread: number;
}
interface NotificationEvent {
  notification: Notification;
  unread: number;
}

/**
 * Keeps the notification badge and feed live over Server-Sent Events while the user is signed in.
 * The browser sends the access cookie with the same-origin EventSource. When the stream fails (for example the
 * 15-minute access token expired and the server answered 401) we make one normal API call, which runs the usual
 * refresh-on-401 flow and resyncs the count, then reconnect with backoff.
 *
 * Returns { fallback }: true while the stream keeps failing, so callers turn polling back on.
 */
export function useNotificationStream(enabled: boolean): { fallback: boolean } {
  const qc = useQueryClient();
  const [fallback, setFallback] = useState(false);

  useEffect(() => {
    if (!enabled || typeof window === 'undefined' || typeof EventSource === 'undefined') {
      setFallback(enabled);
      return;
    }
    let es: EventSource | null = null;
    let failures = 0;
    let timer: ReturnType<typeof setTimeout> | null = null;
    let stopped = false;

    const setUnread = (unread: number) => qc.setQueryData(['me', 'unread-count'], { unread });

    const connect = () => {
      if (stopped) return;
      es = new EventSource(STREAM_URL, { withCredentials: true });
      es.onopen = () => {
        failures = 0;
        setFallback(false);
      };
      es.addEventListener('unread', (ev) => {
        try {
          setUnread((JSON.parse((ev as MessageEvent<string>).data) as UnreadEvent).unread);
        } catch {
          /* ignore malformed event */
        }
      });
      es.addEventListener('notification', (ev) => {
        try {
          const data = JSON.parse((ev as MessageEvent<string>).data) as NotificationEvent;
          setUnread(data.unread);
        } catch {
          /* ignore malformed event */
        }
        // feed lists and the dashboard usually change along with a new notification
        void qc.invalidateQueries({ queryKey: ['me', 'notifications'] });
        void qc.invalidateQueries({ queryKey: ['me', 'dashboard'] });
      });
      es.onerror = () => {
        // EventSource reconnects by itself on network drops, but not after an HTTP error; take over either way.
        es?.close();
        es = null;
        failures += 1;
        if (failures >= FALLBACK_AFTER) setFallback(true);
        void resync().then((signedIn) => {
          if (!signedIn || stopped) return;
          const delay = failures <= 1 ? 1_000 : Math.min(MAX_BACKOFF_MS, 5_000 * 2 ** (failures - 2));
          timer = setTimeout(connect, delay);
        });
      };
    };

    /** One normal API call: refreshes the session on 401 and updates the badge. False when signed out. */
    const resync = async (): Promise<boolean> => {
      try {
        setUnread((await api<UnreadEvent>('/me/notifications/unread-count')).unread);
        return true;
      } catch (e) {
        return !(isApiError(e) && e.status === 401);
      }
    };

    connect();
    return () => {
      stopped = true;
      if (timer) clearTimeout(timer);
      es?.close();
    };
  }, [enabled, qc]);

  return { fallback };
}
