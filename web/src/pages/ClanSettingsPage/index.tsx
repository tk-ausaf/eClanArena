import { useRef, useState, type CSSProperties } from 'react';
import { displayUrl } from '../../app/brand';
import { TIMEZONES } from '../../app/format';
import { useUpdateClan, useUploadClanLogo } from '../../api/hooks';
import type { JoinPolicy } from '../../api/types';
import { ManageTabs, RequireClanManager, useClanContext } from '../../layouts/ClanLayout';
import { ClanCrest } from '../../components/ClanCrest';
import { ColourPicker } from '../../components/ColourPicker';
import { ProblemMessage } from '../../components/ProblemMessage';
import { buildTheme, contrastRatio, isHex, themeVars } from '../../theme/color';

const MAX_LOGO = 2 * 1024 * 1024;

export function ClanSettingsPage() {
  const clan = useClanContext();
  const update = useUpdateClan(clan.slug);
  const logo = useUploadClanLogo(clan.slug);
  const fileRef = useRef<HTMLInputElement>(null);
  const [name, setName] = useState(clan.name);
  const [bio, setBio] = useState(clan.bio ?? '');
  const [timezone, setTimezone] = useState(clan.timezone);
  const [joinPolicy, setJoinPolicy] = useState<JoinPolicy>(clan.joinPolicy);
  const [primary, setPrimary] = useState(clan.theme.primary);
  const [secondary, setSecondary] = useState(clan.theme.secondary);
  const [logoError, setLogoError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);

  const valid = isHex(primary) && isHex(secondary);
  const preview = valid ? buildTheme(primary, secondary) : clan.theme;
  const ratio = valid ? contrastRatio(primary, secondary) : 0;
  const previewStyle = themeVars(preview) as unknown as CSSProperties;

  const reset = () => {
    setName(clan.name);
    setBio(clan.bio ?? '');
    setTimezone(clan.timezone);
    setJoinPolicy(clan.joinPolicy);
    setPrimary(clan.theme.primary);
    setSecondary(clan.theme.secondary);
  };

  return (
    <RequireClanManager clan={clan}>
      <ManageTabs clan={clan} />
      <div className="card space-y-4">
        <h2 className="section-title">Clan settings</h2>
        <div className="flex flex-wrap items-center gap-3">
          <span className="label mb-0 w-24">Logo</span>
          <ClanCrest name={clan.name} logoUrl={clan.logoUrl} theme={clan.theme} size={48} />
          <button className="btn" onClick={() => fileRef.current?.click()} disabled={logo.isPending}>
            Upload new
          </button>
          <span className="text-xs text-site-muted">PNG or JPG, up to 2 MB</span>
          <input
            ref={fileRef}
            type="file"
            accept="image/png,image/jpeg"
            className="hidden"
            onChange={(e) => {
              const f = e.target.files?.[0];
              setLogoError(null);
              if (!f) return;
              if (f.size > MAX_LOGO) return setLogoError('That file is larger than 2 MB.');
              logo.mutate(f);
            }}
          />
        </div>
        {logoError ? <p className="field-error">{logoError}</p> : null}
        <ProblemMessage error={logo.error} />
        <div className="grid gap-3 sm:grid-cols-2">
          <label className="block">
            <span className="label">Name</span>
            <input className="input" value={name} maxLength={40} onChange={(e) => setName(e.target.value)} />
          </label>
          <label className="block">
            <span className="label">URL</span>
            <input className="input" value={displayUrl(`/${clan.slug}`)} readOnly disabled />
            <span className="hint">Only the super admin can change the slug.</span>
          </label>
          <label className="block sm:col-span-2">
            <span className="label">Bio</span>
            <input className="input" value={bio} maxLength={160} onChange={(e) => setBio(e.target.value)} />
          </label>
          <label className="block">
            <span className="label">Time zone</span>
            <select className="input" value={timezone} onChange={(e) => setTimezone(e.target.value)}>
              {TIMEZONES.map((tz) => (
                <option key={tz}>{tz}</option>
              ))}
            </select>
          </label>
          <fieldset>
            <legend className="label">Joining</legend>
            <div className="flex gap-4 text-sm">
              <label className="flex items-center gap-1.5">
                <input type="radio" checked={joinPolicy === 'OPEN'} onChange={() => setJoinPolicy('OPEN')} /> Open to requests
              </label>
              <label className="flex items-center gap-1.5">
                <input type="radio" checked={joinPolicy === 'INVITE_ONLY'} onChange={() => setJoinPolicy('INVITE_ONLY')} /> Invite only
              </label>
            </div>
          </fieldset>
        </div>

        <div>
          <h3 className="section-title">Colours</h3>
          <div className="flex flex-wrap gap-6">
            <ColourPicker label="Primary" value={primary} onChange={setPrimary} />
            <ColourPicker label="Secondary" value={secondary} onChange={setSecondary} />
          </div>
          <p className={`mt-2 text-sm ${preview.contrastWarning ? 'text-amber-700' : 'text-emerald-700'}`}>
            Text on colours adjusted automatically.{' '}
            {!valid ? 'Enter valid hex colours.' : preview.contrastWarning ? `The two colours are very similar (contrast ${ratio.toFixed(2)}). You can still save.` : 'Contrast OK'}
          </p>
        </div>

        <div>
          <h3 className="section-title">Live preview</h3>
          <div style={previewStyle} className="overflow-hidden rounded-xl border border-site-border">
            <div className="flex items-center gap-3 bg-clan-primary px-4 py-3 text-clan-on-primary">
              <ClanCrest name={name || clan.name} logoUrl={clan.logoUrl} theme={preview} size={32} />
              <span className="flex-1 font-bold">{name || clan.name}</span>
              <span className="rounded-lg bg-clan-secondary px-3 py-1 text-sm font-semibold text-clan-on-secondary">Manage</span>
            </div>
            <div className="h-1.5 bg-clan-secondary" />
            <div className="flex items-center gap-3 bg-white p-4">
              <span className="btn-clan">Create tournament</span>
              <span className="rounded-full bg-clan-100 px-2 py-0.5 text-xs font-semibold text-clan-700">Ongoing</span>
            </div>
          </div>
        </div>

        <ProblemMessage error={update.error} />
        {saved && !update.isPending && !update.error ? <p className="text-sm text-emerald-700">Saved.</p> : null}
        <div className="flex justify-end gap-2">
          <button className="btn" onClick={reset}>
            Cancel
          </button>
          <button
            className="btn-clan"
            disabled={!valid || !name.trim() || update.isPending}
            onClick={() =>
              update.mutate(
                { name: name.trim(), bio: bio.trim() || null, timezone, joinPolicy, theme: { primary, secondary }, version: clan.version },
                { onSuccess: () => setSaved(true) },
              )
            }
          >
            Save
          </button>
        </div>
      </div>
    </RequireClanManager>
  );
}
