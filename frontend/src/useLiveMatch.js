import { useEffect, useRef, useState } from 'react';
import { api } from './api.js';

const KEEP_BALLS = 60;

/**
 * Loads the match, then follows it over the WebSocket. If the connection drops it
 * reconnects with the last seq it saw, and the server replays every missed ball.
 */
export function useLiveMatch(matchId) {
  const [match, setMatch] = useState(null);
  const [innings, setInnings] = useState([]);
  const [balls, setBalls] = useState([]);
  const [connection, setConnection] = useState('connecting'); // connecting | live | reconnecting
  const [error, setError] = useState(null);
  const [leaderboard, setLeaderboard] = useState(null);
  const [chat, setChat] = useState([]);
  const lastSeq = useRef(0);

  useEffect(() => {
    let socket;
    let retryTimer;
    let cardTimer;
    let attempts = 0;
    let stopped = false;

    const refreshCards = () => {
      clearTimeout(cardTimer);
      cardTimer = setTimeout(() => {
        api(`/api/matches/${matchId}`).then((d) => { setMatch(d.match); setInnings(d.innings); }).catch(() => {});
      }, 400);
    };

    const onMessage = (event) => {
      let msg;
      try { msg = JSON.parse(event.data); } catch { return; }
      if (msg.type === 'ball') {
        if (msg.seq <= lastSeq.current) return; // already have it
        lastSeq.current = msg.seq;
        setBalls((old) => [msg, ...old].slice(0, KEEP_BALLS));
        if (msg.score) setMatch((m) => (m ? { ...m, score: msg.score } : m));
        refreshCards();
      } else if (msg.type === 'commentary') {
        setBalls((old) => old.map((b) => (b.seq === msg.seq ? { ...b, commentary: msg.text } : b)));
      } else if (msg.type === 'leaderboard') {
        setLeaderboard(msg.leaderboard);
      } else if (msg.type === 'chat') {
        setChat((old) => (old.some((m) => m.id === msg.message.id) ? old : [...old, msg.message].slice(-100)));
      }
    };

    const connect = () => {
      if (stopped) return;
      const proto = location.protocol === 'https:' ? 'wss' : 'ws';
      socket = new WebSocket(`${proto}://${location.host}/ws?matchId=${matchId}&since=${lastSeq.current}`);
      socket.onopen = () => { attempts = 0; setConnection('live'); };
      socket.onmessage = onMessage;
      socket.onclose = () => {
        if (stopped) return;
        setConnection('reconnecting');
        attempts += 1;
        retryTimer = setTimeout(connect, Math.min(1000 * 2 ** attempts, 15000));
      };
    };

    (async () => {
      try {
        const detail = await api(`/api/matches/${matchId}`);
        if (stopped) return;
        setMatch(detail.match);
        setInnings(detail.innings);
        const last = detail.match.score.lastSeq;
        const recent = await api(`/api/matches/${matchId}/balls?since=${Math.max(0, last - 30)}`);
        if (stopped) return;
        setBalls(recent.balls.slice().reverse());
        lastSeq.current = recent.balls.length ? recent.balls[recent.balls.length - 1].seq : last;
        const [board, messages] = await Promise.all([
          api(`/api/matches/${matchId}/leaderboard`).catch(() => ({ leaderboard: [] })),
          api(`/api/matches/${matchId}/chat`).catch(() => ({ messages: [] })),
        ]);
        if (stopped) return;
        setLeaderboard(board.leaderboard);
        setChat(messages.messages);
        connect();
      } catch (e) {
        if (!stopped) setError(e.message);
      }
    })();

    return () => {
      stopped = true;
      clearTimeout(retryTimer);
      clearTimeout(cardTimer);
      socket?.close();
    };
  }, [matchId]);

  return { match, innings, balls, connection, error, leaderboard, chat };
}
