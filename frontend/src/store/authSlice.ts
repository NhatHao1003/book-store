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

function savedToken() {
  try {
    return localStorage.getItem('ecobook-token');
  } catch {
    return null;
  }
}

const initialState: {
  token: string | null;
  user: Account | null;
  bootstrapError?: boolean;
} = {
  token: savedToken(),
  user: null,
};

const slice = createSlice({
  name: 'auth',
  initialState,
  reducers: {
    authenticated(state, action: PayloadAction<Auth>) {
      state.bootstrapError = false;
      state.token = action.payload.token;
      state.user = action.payload.user;
    },
    userLoaded(state, action: PayloadAction<Account>) {
      state.bootstrapError = false;
      state.user = action.payload;
    },
    signedOut(state) {
      state.bootstrapError = false;
      state.token = null;
      state.user = null;
    },
    authLoadFailed(state) {
      state.bootstrapError = true;
    },
  },
});

export const { authenticated, userLoaded, signedOut, authLoadFailed } =
  slice.actions;

export default slice.reducer;
