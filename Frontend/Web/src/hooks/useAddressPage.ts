import { useLocation, useSearch } from "wouter";

/**
 * A portal list's page, kept in the address (`?page=`) and replaced rather than
 * pushed: in the page's state, opening a product from page three of a list
 * and pressing Back came back to page one. Anything else in the address is
 * kept; a page that is not a number is the first.
 */
export function useAddressPage(): [number, (page: number) => void] {
  const [location, navigate] = useLocation();
  const address = useSearch();
  const page = Math.min(100_000, Math.max(1, Number.parseInt(new URLSearchParams(address).get("page") ?? "", 10) || 1));
  const setPage = (next: number) => {
    const query = new URLSearchParams(address);
    if (next > 1) query.set("page", String(next));
    else query.delete("page");
    const tail = query.toString();
    navigate(`${location}${tail ? `?${tail}` : ""}`, { replace: true });
  };
  return [page, setPage];
}
