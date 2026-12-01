import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api } from './client';
import type { DirectoryClan, DirectorySubteam, Page, UserLite } from './types';

/** Cross-clan search used by invite pickers. Empty q lists everything (paged, A–Z). */
export const useDirectoryClans = (q: string, page = 0, size = 20, enabled = true) =>
  useQuery({
    queryKey: ['directory', 'clans', q, page, size],
    queryFn: () => api<Page<DirectoryClan>>('/directory/clans', { query: { q, page, size } }),
    placeholderData: keepPreviousData,
    staleTime: 30_000,
    enabled,
  });

export const useDirectorySubteams = (q: string, page = 0, size = 20, enabled = true) =>
  useQuery({
    queryKey: ['directory', 'subteams', q, page, size],
    queryFn: () => api<Page<DirectorySubteam>>('/directory/subteams', { query: { q, page, size } }),
    placeholderData: keepPreviousData,
    staleTime: 30_000,
    enabled,
  });

export const useDirectoryPlayers = (q: string, page = 0, size = 20, enabled = true) =>
  useQuery({
    queryKey: ['directory', 'players', q, page, size],
    queryFn: () => api<Page<UserLite>>('/directory/players', { query: { q, page, size } }),
    placeholderData: keepPreviousData,
    staleTime: 30_000,
    enabled: enabled && q.trim().length >= 2,
  });
