import { configureStore } from '@reduxjs/toolkit';
import auth from './authSlice';
import { message } from 'antd';

export const store = configureStore({ reducer: { auth } });

store.subscribe(() => {
  const token = store.getState().auth.token;
  try {
    if (token) localStorage.setItem('ecobook-token', token);
    else localStorage.removeItem('ecobook-token');
  } catch {
    message.error(
      'Không thể lưu trạng thái đăng nhập trên trình duyệt. Vui lòng cho phép lưu trữ và thử lại.',
    );
  }
});

export type RootState = ReturnType<typeof store.getState>;

export type AppDispatch = typeof store.dispatch;
