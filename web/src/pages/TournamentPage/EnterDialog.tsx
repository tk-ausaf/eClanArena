import { useState } from 'react';
import { useEnterTournament, useEntryOptions } from '../../api/hooks';
import type { Tournament } from '../../api/types';
import { ClanCrest } from '../../components/ClanCrest';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Modal, Spinner } from '../../components/ui';

/** Lets the caller enter themselves, their clan or their subteam, per GET /entry-options. */
export function EnterDialog({ tournament, open, onClose }: { tournament: Tournament; open: boolean; onClose: () => void }) {
  const options = useEntryOptions(tournament.id, open);
  const enter = useEnterTournament(tournament.id);
  const [choice, setChoice] = useState<string>('');
  const list = options.data ?? [];
  const selected = list.find((o) => `${o.type}:${o.refId}` === choice) ?? (list.length === 1 && !list[0].alreadyEntered ? list[0] : undefined);

  return (
    <Modal open={open} onClose={onClose} title={`Enter ${tournament.name}`}>
      {options.isPending ? (
        <Spinner />
      ) : options.isError ? (
        <ProblemMessage error={options.error} />
      ) : list.length === 0 ? (
        <p className="text-sm text-site-muted">You have nothing you can enter into this tournament.</p>
      ) : (
        <div className="space-y-2">
          {list.map((o) => {
            const key = `${o.type}:${o.refId}`;
            return (
              <label key={key} className={`flex items-center gap-3 rounded-lg border p-2 ${o.alreadyEntered ? 'opacity-50' : 'cursor-pointer hover:bg-gray-50'}`}>
                <input
                  type="radio"
                  name="entry"
                  disabled={o.alreadyEntered}
                  checked={selected ? `${selected.type}:${selected.refId}` === key : false}
                  onChange={() => setChoice(key)}
                />
                <ClanCrest name={o.name} logoUrl={o.logoUrl} size={28} />
                <span className="flex-1 text-sm font-medium">{o.name}</span>
                <span className="text-xs text-site-muted">{o.alreadyEntered ? 'Entered' : o.type.toLowerCase()}</span>
              </label>
            );
          })}
          {tournament.participantType !== 'PLAYER' ? (
            <p className="hint">After entering, set your roster from the Entries tab.</p>
          ) : null}
          {tournament.entryPolicy === 'OPEN' ? <p className="hint">The host approves open entries.</p> : null}
        </div>
      )}
      <ProblemMessage error={enter.error} className="mt-2" />
      <div className="mt-4 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button
          className="btn-clan"
          disabled={!selected || selected.alreadyEntered || enter.isPending}
          onClick={() => selected && enter.mutate({ type: selected.type, refId: selected.refId }, { onSuccess: onClose })}
        >
          Enter
        </button>
      </div>
    </Modal>
  );
}
