import { useEffect } from 'react';
import { axiosClient } from '../../api/axiosClient';
import { useAppDispatch, useAppSelector } from '../../store/hooks';
import { userLoaded } from '../../store/authSlice';

export default function AuthBootstrap() {
  const token = useAppSelector((s) => s.auth.token);
  const dispatch = useAppDispatch();
  useEffect(() => {
    if (!token) return;
    const controller = new AbortController();
    axiosClient
      .get('/auth/me', { signal: controller.signal })
      .then((r) => dispatch(userLoaded(r.data)))
      .catch(() => {});
    return () => controller.abort();
  }, [token, dispatch]);
  return null;
}
