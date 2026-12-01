import { useState } from 'react';
import { useCreateJoinRequest } from '../api/hooks';
import { Modal } from './ui';
import { ProblemMessage } from './ProblemMessage';

export function JoinRequestDialog({ clanSlug, clanName, open, onClose }: { clanSlug: string; clanName: string; open: boolean; onClose: () => void }) {
  const [message, setMessage] = useState('');
  const m = useCreateJoinRequest();
  return (
    <Modal open={open} onClose={onClose} title={`Request to join ${clanName}`}>
      <label className="label" htmlFor="join-msg">
        Message to the admins (optional)
      </label>
      <textarea
        id="join-msg"
        className="input h-24"
        maxLength={200}
        value={message}
        onChange={(e) => setMessage(e.target.value)}
        placeholder="Your position, availability, previous clans…"
      />
      <p className="hint text-right">{message.length}/200</p>
      <ProblemMessage error={m.error} className="mt-2" />
      <div className="mt-3 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button
          className="btn-primary"
          disabled={m.isPending}
          onClick={() =>
            m.mutate(
              { slug: clanSlug, message: message.trim() || undefined },
              {
                onSuccess: () => {
                  setMessage('');
                  onClose();
                },
              },
            )
          }
        >
          Send request
        </button>
      </div>
    </Modal>
  );
}
