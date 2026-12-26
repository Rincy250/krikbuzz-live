import { useEffect, useRef, useState } from 'react';
import { api, ApiError, overText, saveSession, savedSession } from './api.js';
import { useLiveMatch } from './useLiveMatch.js';

const MATCH = 'demo';
const TABS = [
  { id: 'live', label: 'Live' },
  { id: 'predict', label: 'Predict' },
  { id: 'board', label: 'Leaders' },
  { id: 'chat', label: 'Chat' },
  { id: 'ask', label: 'Ask' },
];

export default function App() {
  const live = useLiveMatch(MATCH);
  const [session, setSession] = useState(savedSession);
  const [tab, setTab] = useState('live');
  const [showLogin, setShowLogin] = useState(false);

  const signIn = (s) => { saveSession(s); setSession(s); setShowLogin(false); };
  const signOut = () => { saveSession(null); setSession(null); };
  const needLogin = () => setShowLogin(true);
  // An expired token gives 401: forget it and ask the fan to log in again.
  const onAuthError = (e) => { if (e instanceof ApiError && e.status === 401) { signOut(); needLogin(); } };

  return (
    <>
      <a className="skip" href="#main">Skip to content</a>
      <header className="top">
        <div className="brand">Krik<span>buzz</span> <small>Live</small></div>
        {session ? (
          <div className="who">
            <span>{session.user.name}{session.user.role === 'admin' && ' (admin)'}</span>
            <button className="link" onClick={signOut}>Log out</button>
          </div>
        ) : (
          <button className="primary small" onClick={needLogin}>Log in</button>
        )}
      </header>

      <main id="main">
        <Scoreboard live={live} session={session} onAuthError={onAuthError} />
        <nav className="tabs" aria-label="Sections">
          {TABS.map((t) => (
            <button key={t.id} className={tab === t.id ? 'tab active' : 'tab'}
                    aria-current={tab === t.id ? 'page' : undefined} onClick={() => setTab(t.id)}>
              {t.label}
            </button>
          ))}
        </nav>
        <section className="panel" aria-label={TABS.find((t) => t.id === tab).label}>
          {tab === 'live' && <Feed live={live} />}
          {tab === 'predict' && <Predict live={live} session={session} needLogin={needLogin} onAuthError={onAuthError} />}
          {tab === 'board' && <Leaderboard rows={live.leaderboard} me={session?.user.id} />}
          {tab === 'chat' && <Chat live={live} session={session} needLogin={needLogin} onAuthError={onAuthError} />}
          {tab === 'ask' && <Ask />}
        </section>
      </main>

      {showLogin && <LoginDialog onDone={signIn} onClose={() => setShowLogin(false)} />}
    </>
  );
}

function Scoreboard({ live, session, onAuthError }) {
  const { match, connection, error } = live;
  if (error) return <div className="card error" role="alert">Couldn't load the match: {error}</div>;
  if (!match) return <div className="card skeleton" aria-busy="true">Loading the match…</div>;
  const s = match.score;
  const ballsLeft = match.overs * 6 - (Number(s.overs.split('.')[0]) * 6 + Number(s.overs.split('.')[1]));
  return (
    <div className="card score">
      <div className="row">
        <span className={`pill ${connection}`}>
          {connection === 'live' ? '● Live' : connection === 'reconnecting' ? 'Reconnecting…' : 'Connecting…'}
        </span>
        <span className="muted">Game {s.gameNo} · Innings {s.innings} of 2 · {match.overs} overs</span>
      </div>
      <h1 aria-live="polite">
        <span className="team">{s.battingTeam}</span>
        <span className="runs">{s.runs}/{s.wickets}</span>
        <span className="overs">({s.overs})</span>
      </h1>
      <p className="muted">
        Run rate {s.runRate.toFixed(2)}
        {s.target && !s.result && <> · Need {Math.max(0, s.target - s.runs)} from {ballsLeft} balls</>}
        {' '}· vs {s.bowlingTeam}
      </p>
      {s.result ? <p className="result">{s.result}</p> : (
        <p className="players">
          <span>🏏 {s.striker}*, {s.nonStriker}</span>
          <span>⚾ {s.bowler}</span>
        </p>
      )}
      {session?.user.role === 'admin' && <AdminBowl onAuthError={onAuthError} token={session.token} />}
    </div>
  );
}

function AdminBowl({ token, onAuthError }) {
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState('');
  const bowl = async () => {
    setBusy(true);
    try { await api(`/api/matches/${MATCH}/simulate`, { method: 'POST', body: { balls: 6 }, token }); setNote('Bowled an over.'); }
    catch (e) { onAuthError(e); setNote(e.message); }
    finally { setBusy(false); }
  };
  return <p className="admin"><button className="ghost small" onClick={bowl} disabled={busy}>Admin: bowl 6 balls now</button> <span role="status">{note}</span></p>;
}

function ballLabel(b) {
  if (b.wicketType) return { text: 'W', cls: 'w' };
  if (b.extraType === 'wide') return { text: 'Wd', cls: 'x' };
  if (b.extraType === 'noball') return { text: 'Nb', cls: 'x' };
  if (b.runsBat === 4) return { text: '4', cls: 'b4' };
  if (b.runsBat === 6) return { text: '6', cls: 'b6' };
  return { text: String(b.runs), cls: '' };
}

function Feed({ live }) {
  const { balls, match } = live;
  if (!match) return <p className="muted">Loading…</p>;
  if (!balls.length) return <p className="empty">No balls yet. The first one is on its way.</p>;
  return (
    <ol className="feed" aria-live="polite" aria-relevant="additions" aria-label="Ball by ball">
      {balls.map((b) => {
        const l = ballLabel(b);
        return (
          <li key={b.seq}>
            <span className={`ball ${l.cls}`} aria-hidden="true">{l.text}</span>
            <div>
              <div className="meta">{overText(b)} · {b.bowler} to {b.batter}</div>
              <div className={b.commentary ? '' : 'muted'}>{b.commentary || 'Commentary coming…'}</div>
            </div>
          </li>
        );
      })}
    </ol>
  );
}

const BUCKETS = ['0-5', '6-10', '11+'];

function Predict({ live, session, needLogin, onAuthError }) {
  const open = live.match?.openOver;
  const [bucket, setBucket] = useState(null);
  const [status, setStatus] = useState(null);
  const [mine, setMine] = useState(null);

  const loadMine = () => {
    if (!session) return;
    api(`/api/matches/${MATCH}/predictions`, { token: session.token })
      .then((d) => setMine(d.predictions)).catch(onAuthError);
  };
  useEffect(loadMine, [session, live.leaderboard]); // refresh when an over is scored

  if (!open) return <p className="muted">Loading…</p>;
  const submit = async () => {
    if (!session) return needLogin();
    setStatus({ busy: true });
    try {
      await api(`/api/matches/${MATCH}/predictions`, { method: 'POST', token: session.token,
        body: { innings: open.innings, over: open.over, bucket } });
      setStatus({ ok: `Locked in: ${bucket} runs in over ${open.over}.` });
      loadMine();
    } catch (e) {
      onAuthError(e);
      setStatus({ error: e.status === 423 ? 'Too late: that over has started. Try the next one.' : e.message });
    }
  };
  return (
    <div>
      <h2>How many runs in innings {open.innings}, over {open.over}?</h2>
      <p className="muted">Locks when the over's first ball is bowled. Right bucket 10 points, the next one 3.</p>
      <div className="buckets" role="radiogroup" aria-label="Runs bucket">
        {BUCKETS.map((b) => (
          <button key={b} role="radio" aria-checked={bucket === b} className={bucket === b ? 'bucket chosen' : 'bucket'}
                  onClick={() => setBucket(b)}>{b}</button>
        ))}
      </div>
      <button className="primary wide" disabled={Boolean(session) && (!bucket || status?.busy)} onClick={submit}>
        {session ? 'Lock in prediction' : 'Log in to predict'}
      </button>
      <p role="status" className={status?.error ? 'error-text' : 'ok-text'}>{status?.error || status?.ok}</p>
      {session && (
        <>
          <h3>Your predictions</h3>
          {mine === null ? <p className="muted">Loading…</p> : mine.length === 0 ? <p className="empty">None yet.</p> : (
            <ul className="list">
              {mine.slice(0, 10).map((p) => (
                <li key={`${p.gameNo}-${p.innings}-${p.over}`}>
                  <span>Game {p.gameNo}, inn {p.innings}, over {p.over}: <b>{p.bucket}</b></span>
                  <span className={p.points == null ? 'muted' : p.points ? 'ok-text' : 'muted'}>
                    {p.points == null ? 'waiting' : `${p.points} pts`}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </div>
  );
}

function Leaderboard({ rows, me }) {
  if (rows === null) return <p className="muted">Loading…</p>;
  if (!rows.length) return <p className="empty">No points yet. Predict an over to get on the board.</p>;
  return (
    <table className="board">
      <caption className="sr-only">Prediction leaderboard</caption>
      <thead><tr><th scope="col">#</th><th scope="col">Fan</th><th scope="col">Exact</th><th scope="col">Points</th></tr></thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r.userId} className={r.userId === me ? 'me' : ''}>
            <td>{r.rank}</td><td>{r.name}{r.userId === me && ' (you)'}</td><td>{r.exact}</td><td><b>{r.points}</b></td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function Chat({ live, session, needLogin, onAuthError }) {
  const [text, setText] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const end = useRef(null);
  useEffect(() => { end.current?.scrollIntoView({ block: 'nearest' }); }, [live.chat.length]);

  const send = async (e) => {
    e.preventDefault();
    if (!session) return needLogin();
    if (!text.trim()) return;
    setBusy(true); setError('');
    try {
      await api(`/api/matches/${MATCH}/chat`, { method: 'POST', token: session.token, body: { text } });
      setText('');
    } catch (err) {
      onAuthError(err);
      setError(err.status === 422 ? 'That message was blocked by moderation.'
        : err.status === 429 ? 'Slow down: 5 messages per 10 seconds.' : err.message);
    } finally { setBusy(false); }
  };
  return (
    <div className="chat">
      {live.chat.length === 0 ? <p className="empty">No messages yet. Say hello!</p> : (
        <ul className="messages" aria-live="polite" aria-label="Fan chat">
          {live.chat.map((m) => (
            <li key={m.id} className={m.userId === session?.user.id ? 'mine' : ''}><b>{m.name}</b> {m.text}</li>
          ))}
          <li ref={end} className="end" aria-hidden="true" />
        </ul>
      )}
      <form onSubmit={send} className="composer">
        <label htmlFor="chat-text" className="sr-only">Message</label>
        <input id="chat-text" value={text} maxLength={280} onChange={(e) => setText(e.target.value)}
               placeholder={session ? 'Say something about the match' : 'Log in to chat'} />
        <button className="primary" disabled={busy}>Send</button>
      </form>
      <p role="alert" className="error-text">{error}</p>
    </div>
  );
}

const SUGGESTIONS = ['Who is the top scorer?', 'Who has the most wickets?', 'What do they need to win?', 'Who has hit the most sixes?'];

function Ask() {
  const [question, setQuestion] = useState('');
  const [history, setHistory] = useState([]);
  const [busy, setBusy] = useState(false);
  const ask = async (q) => {
    const asked = (q ?? question).trim();
    if (!asked) return;
    setBusy(true);
    try {
      const { answer } = await api(`/api/matches/${MATCH}/ask`, { method: 'POST', body: { question: asked } });
      setHistory((h) => [{ q: asked, a: answer }, ...h]);
      setQuestion('');
    } catch (e) {
      setHistory((h) => [{ q: asked, a: e.message, error: true }, ...h]);
    } finally { setBusy(false); }
  };
  return (
    <div>
      <h2>Ask the match</h2>
      <p className="muted">Answered only from this match's stored data. If the data can't answer, it says so.</p>
      <form onSubmit={(e) => { e.preventDefault(); ask(); }} className="composer">
        <label htmlFor="ask" className="sr-only">Your question</label>
        <input id="ask" value={question} maxLength={300} onChange={(e) => setQuestion(e.target.value)} placeholder="Ask about this match" />
        <button className="primary" disabled={busy}>{busy ? '…' : 'Ask'}</button>
      </form>
      <div className="chips">
        {SUGGESTIONS.map((s) => <button key={s} className="chip" onClick={() => ask(s)} disabled={busy}>{s}</button>)}
      </div>
      <ul className="answers" aria-live="polite">
        {history.map((h, i) => (
          <li key={i}><div className="q">{h.q}</div><div className={h.error ? 'error-text' : ''}>{h.a}</div></li>
        ))}
      </ul>
    </div>
  );
}

function LoginDialog({ onDone, onClose }) {
  const [mode, setMode] = useState('login');
  const [form, setForm] = useState({ name: '', email: '', password: '' });
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const first = useRef(null);
  const close = useRef(onClose);
  close.current = onClose;
  // Focus the first box only when the dialog opens or switches mode. (New balls
  // re-render the page every 2 seconds, and must not move the cursor.)
  useEffect(() => { first.current?.focus(); }, [mode]);
  useEffect(() => {
    const onKey = (e) => e.key === 'Escape' && close.current();
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, []);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true); setError('');
    try {
      const body = mode === 'signup' ? form : { email: form.email, password: form.password };
      onDone(await api(`/api/auth/${mode}`, { method: 'POST', body }));
    } catch (err) { setError(err.message); } finally { setBusy(false); }
  };
  const field = (key) => (e) => setForm({ ...form, [key]: e.target.value });
  return (
    <div className="backdrop" onClick={onClose}>
      <div className="dialog" role="dialog" aria-modal="true" aria-labelledby="login-title" onClick={(e) => e.stopPropagation()}>
        <h2 id="login-title">{mode === 'login' ? 'Log in' : 'Create an account'}</h2>
        <form onSubmit={submit}>
          {mode === 'signup' && (
            <label>Name<input ref={first} value={form.name} onChange={field('name')} required maxLength={50} autoComplete="name" /></label>
          )}
          <label>Email<input ref={mode === 'login' ? first : null} type="email" value={form.email} onChange={field('email')} required autoComplete="email" /></label>
          <label>Password<input type="password" value={form.password} onChange={field('password')} required minLength={6}
                                autoComplete={mode === 'login' ? 'current-password' : 'new-password'} /></label>
          <p role="alert" className="error-text">{error}</p>
          <button className="primary wide" disabled={busy}>{busy ? 'Please wait…' : mode === 'login' ? 'Log in' : 'Sign up'}</button>
        </form>
        <button className="link" onClick={() => { setMode(mode === 'login' ? 'signup' : 'login'); setError(''); }}>
          {mode === 'login' ? 'New here? Create an account' : 'Have an account? Log in'}
        </button>
        <button className="close" aria-label="Close" onClick={onClose}>×</button>
      </div>
    </div>
  );
}
