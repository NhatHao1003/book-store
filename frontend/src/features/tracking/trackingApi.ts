import { axiosClient } from '../../api/axiosClient';
import type { ClientEvent } from './trackingTypes';

export const trackingApi = {
  visitor: () => axiosClient.post('/tracking/visitor'),
  event: (event: ClientEvent) => axiosClient.post('/tracking/events', event),
};
