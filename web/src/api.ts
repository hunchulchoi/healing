export interface Region {
  id: number;
  code: string;
  name: string;
  level: string;
  parent_id?: number;
  sort_order?: number;
}

export interface ShopListItem {
  id: number;
  name: string;
  lat: number | null;
  lng: number | null;
  address: string;
  road_address?: string;
  phone: string;
  dong_code: string;
  dong_name: string;
  photo?: string | null;
}

export interface ShopDetail extends ShopListItem {
  intro?: string;
  photos: { storage_key: string; alt_text: string | null; is_primary: boolean }[];
  hours: { dayOfWeek: number; openTime: string | null; closeTime: string | null; isClosed: boolean; note: string | null }[];
}

async function get<T>(path: string): Promise<T> {
  const res = await fetch(path);
  if (!res.ok) throw new Error(`${path} -> ${res.status}`);
  return res.json();
}

export const fetchRegions = () => get<Region[]>('/api/regions');

export const fetchShops = (dong?: string) =>
  get<ShopListItem[]>('/api/shops' + (dong ? `?dong=${encodeURIComponent(dong)}` : ''));

export const fetchShop = (id: number) => get<ShopDetail>(`/api/shops/${id}`);
