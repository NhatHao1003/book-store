import { createSlice, type PayloadAction } from '@reduxjs/toolkit';

export interface Account {
  id: number;
  fullName: string;
  email: string;
  phone: string;
  address: string | null;
  role: 'CUSTOMER' | 'ADMIN';
}

export interface Auth {
  token: string;
  user: Account;
}

const initialState: { token: string | null; user: Account | null } = {
  token: localStorage.getItem('ecobook-token'),
  user: null,
};

const slice = createSlice({
  name: 'auth',
  initialState,
  reducers: {
    authenticated(state, action: PayloadAction<Auth>) {
      state.token = action.payload.token;
      state.user = action.payload.user;
    },
    userLoaded(state, action: PayloadAction<Account>) {
      state.user = action.payload;
    },
    signedOut(state) {
      state.token = null;
      state.user = null;
    },
  },
});

export const { authenticated, userLoaded, signedOut } = slice.actions;

export default slice.reducer;
