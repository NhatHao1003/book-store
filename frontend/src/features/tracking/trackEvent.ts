import { trackingApi } from './trackingApi';
import type { ClientEvent } from './trackingTypes';

let visitorInit: Promise<unknown> | undefined;

// Call without awaiting from UI handlers. No retry, no toast, no business query invalidation.
export async function trackEvent(event: ClientEvent): Promise<void> {
  try {
    visitorInit ??= trackingApi.visitor().catch((error: unknown) => {
      visitorInit = undefined;
      throw error;
    });
    await visitorInit;
    await trackingApi.event(event);
  } catch {
    // Best effort: the user can continue shopping when analytics is unavailable.
  }
}
