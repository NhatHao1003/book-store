import { axiosClient } from '../../api/axiosClient';
import type { Analytics } from './trackingTypes';

export async function getAnalytics(from: string, to: string): Promise<Analytics> {
  return (await axiosClient.get('/admin/analytics', { params: { from, to } })).data;
}
