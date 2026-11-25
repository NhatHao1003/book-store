import axios from 'axios';
import { store } from '../store';
import { signedOut } from '../store/authSlice';

export const axiosClient = axios.create({
  baseURL: '/api',
  withCredentials: true,
  timeout: 20000,
  headers: { 'X-Requested-With': 'XMLHttpRequest' },
});

axiosClient.interceptors.request.use((config) => {
  const token = store.getState().auth.token;
  if (token && !config.headers.has('Authorization'))
    config.headers.Authorization = `Bearer ${token}`;
  return config;
});

axiosClient.interceptors.response.use(
  (response) => response,
  (error) => {
    const token = store.getState().auth.token;
    if (
      token &&
      error.config?.headers?.Authorization === `Bearer ${token}` &&
      (error.response?.status === 401 ||
        error.response?.data?.code === 'ACCOUNT_BLOCKED')
    )
      store.dispatch(signedOut());
    return Promise.reject(error);
  },
);

export function apiError(error: unknown): string {
  if (axios.isAxiosError(error))
    return (
      error.response?.data?.detail ??
      'Không kết nối được máy chủ. Vui lòng kiểm tra backend và thử lại.'
    );
  return error instanceof Error
    ? error.message
    : 'Có lỗi xảy ra. Vui lòng thử lại.';
}
