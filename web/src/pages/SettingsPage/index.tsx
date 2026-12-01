import { useEffect, useRef, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { PLATFORM_LABEL, TIMEZONES } from '../../app/format';
import {
  useDeleteMe, useDisconnectGoogle, useLeaveClan, useSetPassword, useSetPrimaryClan, useUpdateMe, useUpdatePrefs, useUploadAvatar,
} from '../../api/hooks';
import type { NotificationPrefs, Platform } from '../../api/types';
import { API_BASE } from '../../api/client';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Avatar, Confirm } from '../../components/ui';
import { PASSWORD_RE } from '../SignupPage';

function Row({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="grid gap-2 border-b border-site-border py-4 last:border-0 sm:grid-cols-[180px_1fr]">
      <div className="text-sm font-semibold">{title}</div>
      <div>{children}</div>
    </div>
  );
}

function ProfileSection() {
  const { me, refresh } = useAuth();
  const update = useUpdateMe();
  const avatar = useUploadAvatar();
  const fileRef = useRef<HTMLInputElement>(null);
  const [displayName, setDisplayName] = useState(me?.displayName ?? '');
  const [efootballId, setEfootballId] = useState(me?.efootballId ?? '');
  const [platform, setPlatform] = useState<Platform | ''>(me?.platform ?? '');
  const [timezone, setTimezone] = useState(me?.timezone ?? 'UTC');
  const [saved, setSaved] = useState(false);
  if (!me) return null;
  return (
    <div className="space-y-3">
      <div className="flex items-center gap-3">
        <Avatar name={me.displayName} url={me.avatarUrl} size={48} />
        <button className="btn" onClick={() => fileRef.current?.click()} disabled={avatar.isPending}>
          Change avatar
        </button>
        <input
          ref={fileRef}
          type="file"
          accept="image/png,image/jpeg,image/webp"
          className="hidden"
          onChange={(e) => {
            const f = e.target.files?.[0];
            if (f) avatar.mutate(f, { onSuccess: () => void refresh() });
          }}
        />
      </div>
      <ProblemMessage error={avatar.error} />
      <div className="grid gap-3 sm:grid-cols-2">
        <label>
          <span className="label">Display name</span>
          <input className="input" value={displayName} maxLength={40} onChange={(e) => setDisplayName(e.target.value)} />
        </label>
        <label>
          <span className="label">eFootball ID</span>
          <input className="input" value={efootballId} maxLength={40} onChange={(e) => setEfootballId(e.target.value)} />
        </label>
        <label>
          <span className="label">Platform</span>
          <select className="input" value={platform} onChange={(e) => setPlatform(e.target.value as Platform | '')}>
            <option value="">Not set</option>
            {(Object.keys(PLATFORM_LABEL) as Platform[]).map((p) => (
              <option key={p} value={p}>
                {PLATFORM_LABEL[p]}
              </option>
            ))}
          </select>
        </label>
        <label>
          <span className="label">Time zone</span>
          <select className="input" value={timezone} onChange={(e) => setTimezone(e.target.value)}>
            {TIMEZONES.map((tz) => (
              <option key={tz}>{tz}</option>
            ))}
          </select>
        </label>
      </div>
      <ProblemMessage error={update.error} />
      <button
        className="btn-primary"
        disabled={update.isPending || !displayName.trim()}
        onClick={() =>
          update.mutate(
            { displayName: displayName.trim(), efootballId: efootballId.trim() || null, platform: platform || null, timezone },
            { onSuccess: () => { setSaved(true); void refresh(); } },
          )
        }
      >
        {saved && !update.isPending ? 'Saved' : 'Save profile'}
      </button>
    </div>
  );
}

function LoginSection() {
  const { me, refresh } = useAuth();
  const disconnect = useDisconnectGoogle();
  const setPw = useSetPassword();
  const [current, setCurrent] = useState('');
  const [pw, setPw1] = useState('');
  const [showPw, setShowPw] = useState(false);
  const [done, setDone] = useState(false);
  if (!me) return null;
  const valid = PASSWORD_RE.test(pw);
  return (
    <div className="space-y-3 text-sm">
      <div className="flex flex-wrap items-center gap-3">
        {me.googleLinked ? (
          <>
            <span>Google connected</span>
            <button
              className="btn"
              disabled={!me.hasPassword || disconnect.isPending}
              title={me.hasPassword ? undefined : 'Set a password first'}
              onClick={() => disconnect.mutate(undefined, { onSuccess: () => void refresh() })}
            >
              Disconnect
            </button>
          </>
        ) : (
          <>
            <span className="text-site-muted">Google not connected</span>
            <a className="btn" href={`${API_BASE}/auth/oauth2/google?next=%2Fsettings`}>
              Connect Google
            </a>
          </>
        )}
      </div>
      <ProblemMessage error={disconnect.error} />
      {!showPw ? (
        <button className="btn" onClick={() => setShowPw(true)}>
          {me.hasPassword ? 'Change password' : 'Set password'}
        </button>
      ) : (
        <div className="max-w-sm space-y-2">
          {me.hasPassword ? (
            <input className="input" type="password" placeholder="Current password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} />
          ) : null}
          <input className="input" type="password" placeholder="New password" autoComplete="new-password" value={pw} onChange={(e) => setPw1(e.target.value)} />
          <p className="hint">8+ characters, 1 number</p>
          <ProblemMessage error={setPw.error} />
          {done ? <p className="text-emerald-700">Password saved.</p> : null}
          <button
            className="btn-primary"
            disabled={!valid || setPw.isPending}
            onClick={() =>
              setPw.mutate(
                { currentPassword: me.hasPassword ? current : undefined, newPassword: pw },
                { onSuccess: () => { setDone(true); setPw1(''); setCurrent(''); void refresh(); } },
              )
            }
          >
            Save password
          </button>
        </div>
      )}
    </div>
  );
}

function PrefsSection() {
  const { me, refresh } = useAuth();
  const update = useUpdatePrefs();
  const [prefs, setPrefs] = useState<NotificationPrefs | null>(me?.notificationPrefs ?? null);
  useEffect(() => setPrefs(me?.notificationPrefs ?? null), [me?.notificationPrefs]);
  if (!prefs) return null;
  const toggle = (k: keyof NotificationPrefs) => {
    const nextPrefs = { ...prefs, [k]: !prefs[k] };
    setPrefs(nextPrefs);
    update.mutate(nextPrefs, { onSuccess: () => void refresh() });
  };
  const items: [keyof NotificationPrefs, string][] = [
    ['joinRequestDecisions', 'Join request decisions'],
    ['tournamentInvites', 'Tournament invites'],
    ['resultsRecorded', 'Results recorded'],
  ];
  return (
    <div className="space-y-1.5 text-sm">
      {items.map(([k, label]) => (
        <label key={k} className="flex items-center gap-2">
          <input type="checkbox" checked={prefs[k]} onChange={() => toggle(k)} /> {label}
        </label>
      ))}
      <ProblemMessage error={update.error} />
    </div>
  );
}

function PrimaryClanSection() {
  const { me, refresh } = useAuth();
  const set = useSetPrimaryClan();
  if (!me || me.memberships.length === 0) return <p className="text-sm text-site-muted">Join a clan to choose one.</p>;
  return (
    <div className="text-sm">
      <select
        className="input max-w-xs"
        value={me.primaryClanId ?? ''}
        onChange={(e) => e.target.value && set.mutate(e.target.value, { onSuccess: () => void refresh() })}
      >
        <option value="">First clan joined (default)</option>
        {me.memberships.map((m) => (
          <option key={m.clanId} value={m.clanId}>
            {m.clanName}
          </option>
        ))}
      </select>
      <p className="hint">Shown next to your name on the global leaderboard.</p>
      <ProblemMessage error={set.error} />
    </div>
  );
}

function DangerSection() {
  const { me, refresh } = useAuth();
  const navigate = useNavigate();
  const leave = useLeaveClan();
  const del = useDeleteMe();
  const [leaveSlug, setLeaveSlug] = useState('');
  const [confirmLeave, setConfirmLeave] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);
  if (!me) return null;
  const leaving = me.memberships.find((m) => m.clanSlug === leaveSlug);
  return (
    <div className="flex flex-wrap items-center gap-2">
      <select className="input w-auto" value={leaveSlug} onChange={(e) => setLeaveSlug(e.target.value)} aria-label="Clan to leave">
        <option value="">Leave a clan…</option>
        {me.memberships
          .filter((m) => !m.roles.includes('OWNER'))
          .map((m) => (
            <option key={m.clanId} value={m.clanSlug}>
              {m.clanName}
            </option>
          ))}
      </select>
      <button className="btn" disabled={!leaving} onClick={() => setConfirmLeave(true)}>
        Leave
      </button>
      <button className="btn-danger ml-auto" onClick={() => setConfirmDelete(true)}>
        Delete account
      </button>
      <ProblemMessage error={leave.error || del.error} className="w-full" />
      <Confirm
        open={confirmLeave}
        title={`Leave ${leaving?.clanName ?? 'clan'}?`}
        message="You'll lose your roles there. Past results stay."
        danger
        confirmLabel="Leave"
        busy={leave.isPending}
        onClose={() => setConfirmLeave(false)}
        onConfirm={() =>
          leave.mutate({ slug: leaveSlug, userId: me.id }, { onSuccess: () => { setConfirmLeave(false); setLeaveSlug(''); void refresh(); } })
        }
      />
      <Confirm
        open={confirmDelete}
        title="Delete your account?"
        message="This removes your profile and memberships. Results already recorded stay in tournament history under an anonymous name. This cannot be undone."
        danger
        confirmLabel="Delete account"
        busy={del.isPending}
        onClose={() => setConfirmDelete(false)}
        onConfirm={() => del.mutate(undefined, { onSuccess: async () => { await refresh(); navigate('/'); } })}
      />
    </div>
  );
}

export function SettingsPage() {
  return (
    <div className="mx-auto max-w-3xl">
      <h1 className="page-title">Settings</h1>
      <div className="card mt-4 py-0">
        <Row title="Profile">
          <ProfileSection />
        </Row>
        <Row title="Login">
          <LoginSection />
        </Row>
        <Row title="Primary clan">
          <PrimaryClanSection />
        </Row>
        <Row title="Email alerts">
          <PrefsSection />
        </Row>
        <Row title="Danger zone">
          <DangerSection />
        </Row>
      </div>
    </div>
  );
}
