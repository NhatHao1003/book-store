import { Heart } from 'lucide-react';
import { Button, Modal, message } from 'antd';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useFavorites } from '../../hooks/useFavorites';

export default function FavoriteButton({ id, title }: { id: number; title: string }) {
  const { ids, toggle, ready, authenticated } = useFavorites();
  const [loginPromptOpen, setLoginPromptOpen] = useState(false);
  const navigate = useNavigate();
  const saved = ids.includes(id);
  return <>
    <button type="button" className="favorite-button" disabled={!ready} aria-label={`${saved ? 'Bỏ yêu thích' : 'Yêu thích'} ${title}`} aria-pressed={saved} title={saved ? 'Bỏ yêu thích' : 'Lưu vào yêu thích'} onClick={() => {
      if (!authenticated) {
        setLoginPromptOpen(true);
        return;
      }
      try { toggle(id); }
      catch { message.error('Không thể lưu yêu thích. Vui lòng kiểm tra quyền lưu trữ của trình duyệt.'); }
    }}><Heart size={20} fill={saved ? 'currentColor' : 'none'} /></button>
    <Modal
      open={loginPromptOpen}
      title="Hãy đăng nhập để sử dụng tính năng yêu thích"
      footer={<Button type="primary" onClick={() => navigate(`/login?redirect=${encodeURIComponent(`/books/${id}`)}`)}>Đăng nhập / Đăng ký</Button>}
      onCancel={() => setLoginPromptOpen(false)}
    >
      Tính năng yêu thích chỉ dành cho khách hàng đã đăng nhập.
    </Modal>
  </>;
}
