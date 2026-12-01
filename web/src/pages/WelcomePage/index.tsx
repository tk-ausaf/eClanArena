import { useRef } from 'react';
import { useForm } from 'react-hook-form';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { safeNext, useAuth } from '../../app/auth';
import { PLATFORM_LABEL, TIMEZONES } from '../../app/format';
import { useUpdateMe, useUploadAvatar } from '../../api/hooks';
import type { Platform, UpdateMeRequest } from '../../api/types';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Avatar } from '../../components/ui';

interface FormValues {
  displayName: string;
  username: string;
  efootballId: string;
  platform: Platform | '';
  timezone: string;
}

/** P3: shown once after first login (mainly after Google sign-up). */
export function WelcomePage() {
  const { me, refresh } = useAuth();
  const [params] = useSearchParams();
  const next = safeNext(params.get('next'));
  const navigate = useNavigate();
  const update = useUpdateMe();
  const avatar = useUploadAvatar();
  const fileRef = useRef<HTMLInputElement>(null);
  const { register, handleSubmit, formState: { errors } } = useForm<FormValues>({
    defaultValues: {
      displayName: me?.displayName ?? '',
      username: me?.username ?? '',
      efootballId: me?.efootballId ?? '',
      platform: me?.platform ?? '',
      timezone: me?.timezone || Intl.DateTimeFormat().resolvedOptions().timeZone,
    },
  });
  if (!me) return null;

  const finish = async (body: UpdateMeRequest) => {
    await update.mutateAsync({ ...body, profileCompleted: true });
    await refresh();
    navigate(next, { replace: true });
  };

  const onSubmit = handleSubmit((v) =>
    finish({
      displayName: v.displayName,
      username: v.username.toLowerCase(),
      efootballId: v.efootballId || null,
      platform: v.platform || null,
      timezone: v.timezone,
    }).catch(() => undefined),
  );

  return (
    <div className="mx-auto max-w-xl">
      <form className="card space-y-4 p-6" onSubmit={onSubmit}>
        <div className="flex items-center justify-between">
          <h1 className="page-title">Set up your player card</h1>
          <span className="text-xs text-site-muted">Step 1 of 1</span>
        </div>
        <div className="flex items-center gap-3">
          <Avatar name={me.displayName} url={me.avatarUrl} size={56} />
          <button type="button" className="btn" onClick={() => fileRef.current?.click()} disabled={avatar.isPending}>
            Upload photo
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
        <div>
          <label className="label">Display name</label>
          <input className="input" {...register('displayName', { required: 'Enter a display name', maxLength: 40 })} />
          {errors.displayName ? <p className="field-error">{errors.displayName.message}</p> : null}
        </div>
        <div>
          <label className="label">Username</label>
          <input className="input lowercase" {...register('username', { required: true, pattern: { value: /^[a-zA-Z0-9_]{3,20}$/, message: '3-20 letters, numbers or underscores' } })} />
          {errors.username ? <p className="field-error">{errors.username.message}</p> : null}
        </div>
        <div>
          <label className="label">
            eFootball ID <span className="font-normal text-site-muted">optional</span>
          </label>
          <input className="input" placeholder="ARJ-4471-XK" {...register('efootballId', { maxLength: 40 })} />
        </div>
        <fieldset>
          <legend className="label">Platform</legend>
          <div className="flex flex-wrap gap-4 text-sm">
            {(Object.keys(PLATFORM_LABEL) as Platform[]).map((p) => (
              <label key={p} className="flex items-center gap-1.5">
                <input type="radio" value={p} {...register('platform')} /> {PLATFORM_LABEL[p]}
              </label>
            ))}
          </div>
        </fieldset>
        <div>
          <label className="label">Time zone</label>
          <select className="input" {...register('timezone')}>
            {TIMEZONES.map((tz) => (
              <option key={tz} value={tz}>
                {tz}
              </option>
            ))}
          </select>
        </div>
        <ProblemMessage error={update.error} />
        <div className="flex justify-end gap-2">
          <button type="button" className="btn" disabled={update.isPending} onClick={() => finish({}).catch(() => undefined)}>
            Skip for now
          </button>
          <button type="submit" className="btn-primary" disabled={update.isPending}>
            Save
          </button>
        </div>
      </form>
    </div>
  );
}
