declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => { open: () => void };
  }
}

let razorpayLoadPromise: Promise<void> | null = null;

/**
 * Load the provider SDK once for both marketplaces. A failed/stale script node
 * is removed and every attempt has a timeout, so a later retry cannot wait on an
 * error event that was already emitted.
 */
export function ensureRazorpayCheckout(loadErrorMessage: string): Promise<void> {
  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return Promise.reject(new Error(loadErrorMessage));
  }
  if (window.Razorpay) return Promise.resolve();
  if (razorpayLoadPromise) return razorpayLoadPromise;

  razorpayLoadPromise = new Promise<void>((resolve, reject) => {
    let script = document.querySelector<HTMLScriptElement>('script[data-qe-razorpay="true"]');
    if (script && script.dataset.qeRazorpayState !== 'loading') {
      script.remove();
      script = null;
    }

    const isNewScript = script === null;
    if (!script) {
      script = document.createElement('script');
      script.src = 'https://checkout.razorpay.com/v1/checkout.js';
      script.async = true;
      script.dataset.qeRazorpay = 'true';
      script.dataset.qeRazorpayState = 'loading';
    }
    const activeScript = script;
    let settled = false;
    let timeoutId: number;

    const finish = (loaded: boolean) => {
      if (settled) return;
      settled = true;
      window.clearTimeout(timeoutId);
      activeScript.removeEventListener('load', handleLoad);
      activeScript.removeEventListener('error', handleError);
      if (loaded && window.Razorpay) {
        activeScript.dataset.qeRazorpayState = 'loaded';
        resolve();
        return;
      }
      activeScript.dataset.qeRazorpayState = 'failed';
      activeScript.remove();
      reject(new Error(loadErrorMessage));
    };
    const handleLoad = () => finish(Boolean(window.Razorpay));
    const handleError = () => finish(false);

    activeScript.addEventListener('load', handleLoad, { once: true });
    activeScript.addEventListener('error', handleError, { once: true });
    timeoutId = window.setTimeout(() => finish(false), 15000);

    if (window.Razorpay) finish(true);
    else if (isNewScript) document.head.appendChild(activeScript);
  }).finally(() => {
    razorpayLoadPromise = null;
  });

  return razorpayLoadPromise;
}
