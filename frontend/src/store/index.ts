import { configureStore } from '@reduxjs/toolkit';
import auth from './authSlice';

export const store = configureStore({ reducer: { auth } });

store.subscribe(() => {
  const token = store.getState().auth.token;
  if (token) localStorage.setItem('ecobook-token', token);
  else localStorage.removeItem('ecobook-token');
});

export type RootState = ReturnType<typeof store.getState>;

export type AppDispatch = typeof store.dispatch;
