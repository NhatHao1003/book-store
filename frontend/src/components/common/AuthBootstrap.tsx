import { useEffect } from 'react';
import { axiosClient } from '../../api/axiosClient';
import { useAppDispatch, useAppSelector } from '../../store/hooks';
import { userLoaded, authLoadFailed } from '../../store/authSlice';
import { useQueryClient } from '@tanstack/react-query';

export default function AuthBootstrap() {
  const token = useAppSelector((s) => s.auth.token);
  const dispatch = useAppDispatch();
  const client = useQueryClient();
  const accountId = useAppSelector((s) => s.auth.user?.id);
  useEffect(() => {
    return () => {
      if (accountId == null) return;
      void client.cancelQueries({ queryKey: ['my-review', accountId] });
      client.removeQueries({ queryKey: ['my-review', accountId] });
      void client.cancelQueries({ queryKey: ['admin-reviews', accountId] });
      client.removeQueries({ queryKey: ['admin-reviews', accountId] });
    };
  }, [accountId, client]);
  useEffect(() => {
    if (!token) return;
    const controller = new AbortController();
    axiosClient
      .get('/auth/me', { signal: controller.signal })
      .then((r) => dispatch(userLoaded(r.data)))
      .catch(() => { if (!controller.signal.aborted) dispatch(authLoadFailed()); });
    return () => controller.abort();
  }, [token, dispatch]);
  return null;
}
