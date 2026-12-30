type FetchFn = typeof fetch;
type RefreshFn = () => Promise<boolean>;

export function createAuthFetch(
  fetchImpl: FetchFn,
  refreshImpl: RefreshFn,
): FetchFn {
  return async (input, init) => {
    const requestInit: RequestInit = {
      credentials: "same-origin",
      cache: "no-store",
      ...init,
    };

    const response = await fetchImpl(input, requestInit);

    if (response.status !== 401) {
      return response;
    }

    const refreshed = await refreshImpl();

    if (!refreshed) {
      return response;
    }

    return fetchImpl(input, requestInit);
  };
}
