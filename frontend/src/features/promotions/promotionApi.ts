import { axiosClient } from '../../api/axiosClient';
import type { AvailableVoucher } from '../../api/contracts';

export async function getAvailableVouchers(token: string, signal?: AbortSignal) {
  return (await axiosClient.get<AvailableVoucher[]>('/promotions/available', {
    signal, headers: { Authorization: `Bearer ${token}` },
  })).data;
}
