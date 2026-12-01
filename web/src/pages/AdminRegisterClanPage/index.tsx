import { useState } from 'react';
import { Link } from 'react-router-dom';
import { displayUrl } from '../../app/brand';
import { TIMEZONES } from '../../app/format';
import { isReserved, slugify, SLUG_PATTERN } from '../../app/reserved';
import { useAdminUploadLogo, useRegisterClan, useSlugAvailable } from '../../api/hooks';
import type { RegisterClanResponse, UserLite } from '../../api/types';
import { ColourPicker } from '../../components/ColourPicker';
import { ProblemMessage } from '../../components/ProblemMessage';
import { UserPicker, useDebounced } from '../../components/UserPicker';
import { buildTheme, isHex } from '../../theme/color';

/** A2 */
export function AdminRegisterClanPage() {
  const register = useRegisterClan();
  const uploadLogo = useAdminUploadLogo();
  const [name, setName] = useState('');
  const [slug, setSlug] = useState('');
  const [slugTouched, setSlugTouched] = useState(false);
  const [ownerMode, setOwnerMode] = useState<'user' | 'invite'>('user');
  const [owner, setOwner] = useState<UserLite[]>([]);
  const [inviteEmail, setInviteEmail] = useState('');
  const [primary, setPrimary] = useState('#993556');
  const [secondary, setSecondary] = useState('#F4C0D1');
  const [timezone, setTimezone] = useState(Intl.DateTimeFormat().resolvedOptions().timeZone);
  const [logo, setLogo] = useState<File | null>(null);
  const [done, setDone] = useState<RegisterClanResponse | null>(null);
  const [copied, setCopied] = useState(false);

  const dslug = useDebounced(slug, 300);
  const localSlugError = !slug ? null : isReserved(slug) ? 'That word is reserved.' : !SLUG_PATTERN.test(slug) ? 'Lowercase letters, numbers and dashes.' : null;
  const avail = useSlugAvailable(localSlugError ? '' : dslug);
  const theme = isHex(primary) && isHex(secondary) ? buildTheme(primary, secondary) : null;
  const ownerOk = ownerMode === 'user' ? owner.length === 1 : true;
  const canSubmit = name.trim().length >= 2 && !!slug && !localSlugError && avail.data?.available !== false && !!theme && ownerOk;

  if (done) {
    return (
      <div className="card mx-auto max-w-xl space-y-3">
        <h1 className="page-title">{done.name} is registered</h1>
        <p className="text-sm">
          Page:{' '}
          <Link to={`/${done.slug}`} className="btn-link">
            {displayUrl(`/${done.slug}`)}
          </Link>
        </p>
        {done.ownerInviteUrl ? (
          <div className="space-y-2">
            <p className="text-sm">Send this owner invite link. The clan is active now; the owner role is claimed on first login.</p>
            <div className="flex gap-2">
              <input readOnly className="input font-mono text-xs" value={done.ownerInviteUrl} onFocus={(e) => e.currentTarget.select()} />
              <button
                className="btn"
                onClick={() => {
                  void navigator.clipboard.writeText(done.ownerInviteUrl ?? '').then(() => setCopied(true));
                }}
              >
                {copied ? 'Copied' : 'Copy'}
              </button>
            </div>
          </div>
        ) : (
          <p className="text-sm">Owner: @{done.owner?.username}</p>
        )}
        <div className="flex gap-2">
          <Link to="/admin/clans" className="btn">
            Back to clans
          </Link>
          <button
            className="btn-primary"
            onClick={() => {
              setDone(null);
              setName('');
              setSlug('');
              setSlugTouched(false);
              setOwner([]);
              setInviteEmail('');
              setLogo(null);
            }}
          >
            Register another
          </button>
        </div>
      </div>
    );
  }

  const submit = async () => {
    if (!theme) return;
    const res = await register.mutateAsync({
      name: name.trim(),
      slug,
      ownerUsername: ownerMode === 'user' ? owner[0]?.username ?? null : null,
      ownerInvite: ownerMode === 'invite',
      ownerInviteEmail: ownerMode === 'invite' ? inviteEmail.trim() || null : null,
      theme: { primary, secondary },
      timezone,
    });
    if (logo) await uploadLogo.mutateAsync({ id: res.id, file: logo }).catch(() => undefined);
    setDone(res);
  };

  return (
    <div className="card mx-auto max-w-2xl space-y-4">
      <h1 className="page-title">Register clan</h1>
      <label className="block">
        <span className="label">Clan name</span>
        <input
          className="input"
          value={name}
          maxLength={40}
          onChange={(e) => {
            setName(e.target.value);
            if (!slugTouched) setSlug(slugify(e.target.value));
          }}
        />
      </label>
      <label className="block">
        <span className="label">Slug</span>
        <div className="flex items-center gap-1 text-sm">
          <span className="text-site-muted">{displayUrl('/')}</span>
          <input
            className="input"
            value={slug}
            onChange={(e) => {
              setSlugTouched(true);
              setSlug(slugify(e.target.value));
            }}
          />
        </div>
        {localSlugError ? (
          <p className="field-error">{localSlugError}</p>
        ) : avail.data && avail.data.slug === slug ? (
          avail.data.available ? <p className="hint text-emerald-700">available</p> : <p className="field-error">{avail.data.reason === 'RESERVED' ? 'That word is reserved.' : 'Already taken.'}</p>
        ) : null}
      </label>
      <fieldset className="space-y-2">
        <legend className="label">Owner</legend>
        <div className="flex gap-4 text-sm">
          <label className="flex items-center gap-1.5">
            <input type="radio" checked={ownerMode === 'user'} onChange={() => setOwnerMode('user')} /> Existing player
          </label>
          <label className="flex items-center gap-1.5">
            <input type="radio" checked={ownerMode === 'invite'} onChange={() => setOwnerMode('invite')} /> Invite (no account yet)
          </label>
        </div>
        {ownerMode === 'user' ? (
          <UserPicker value={owner} onChange={setOwner} max={1} placeholder="Search player by username" />
        ) : (
          <div>
            <input className="input" type="email" placeholder="Owner's email (optional: we'll email the link)" value={inviteEmail} onChange={(e) => setInviteEmail(e.target.value)} />
            <p className="hint">An invite link is generated either way.</p>
          </div>
        )}
      </fieldset>
      <div className="flex flex-wrap gap-6">
        <ColourPicker label="Primary" value={primary} onChange={setPrimary} />
        <ColourPicker label="Secondary" value={secondary} onChange={setSecondary} />
      </div>
      {theme?.contrastWarning ? <p className="text-sm text-amber-700">The two colours are very similar.</p> : null}
      {theme ? (
        <div className="overflow-hidden rounded-lg border border-site-border">
          <div className="px-3 py-2 font-bold" style={{ background: theme.primary, color: theme.onPrimary }}>
            {name || 'Clan name'}
          </div>
          <div className="h-1.5" style={{ background: theme.secondary }} />
        </div>
      ) : null}
      <label className="block">
        <span className="label">Logo</span>
        <input type="file" accept="image/png,image/jpeg" onChange={(e) => setLogo(e.target.files?.[0] ?? null)} />
      </label>
      <label className="block">
        <span className="label">Time zone</span>
        <select className="input" value={timezone} onChange={(e) => setTimezone(e.target.value)}>
          {TIMEZONES.map((tz) => (
            <option key={tz}>{tz}</option>
          ))}
        </select>
      </label>
      <ProblemMessage error={register.error} />
      <div className="flex justify-end gap-2">
        <Link to="/admin/clans" className="btn">
          Cancel
        </Link>
        <button className="btn-primary" disabled={!canSubmit || register.isPending} onClick={() => submit().catch(() => undefined)}>
          Register
        </button>
      </div>
    </div>
  );
}
