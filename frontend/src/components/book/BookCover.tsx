import { useState, useEffect } from 'react';
import type { Book } from '../../types/book';

export default function BookCover({
  book,
  small = false,
}: {
  book: Book;
  small?: boolean;
}) {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [book.coverUrl]);
  if (book.coverUrl && !failed)
    return (
      <img
        className={`book-image ${small ? 'small' : ''}`}
        src={book.coverUrl}
        alt={`Bìa sách ${book.title}`}
        loading="lazy"
        onError={() => setFailed(true)}
      />
    );
  return (
    <div
      className={`book-cover ${small ? 'small' : ''}`}
      style={{
        background: `linear-gradient(135deg, ${book.color}, color-mix(in srgb, ${book.color} 72%, black))`,
        color: book.accent,
      }}
    >
      <span className="cover-edition">ECOBOOK · TUYỂN CHỌN</span>
      <div className="cover-title">
        <strong>{book.title}</strong>
        <i />
        <span>{book.subtitle}</span>
      </div>
      <span className="cover-author">{book.author}</span>
    </div>
  );
}
