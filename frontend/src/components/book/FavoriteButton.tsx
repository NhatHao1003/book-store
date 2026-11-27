import { Heart } from 'lucide-react';
import { message } from 'antd';
import { useFavorites } from '../../hooks/useFavorites';

export default function FavoriteButton({ id, title }: { id: number; title: string }) {
  const { ids, toggle, ready } = useFavorites();
  const saved = ids.includes(id);
  return <button type="button" className="favorite-button" disabled={!ready} aria-label={`${saved ? 'Bỏ yêu thích' : 'Yêu thích'} ${title}`} aria-pressed={saved} title={saved ? 'Bỏ yêu thích' : 'Lưu vào yêu thích'} onClick={() => {
    try { toggle(id); }
    catch { message.error('Không thể lưu yêu thích. Vui lòng kiểm tra quyền lưu trữ của trình duyệt.'); }
  }}><Heart size={20} fill={saved ? 'currentColor' : 'none'} /></button>;
}
