import { useState } from 'react';
import { useCategories } from '../../hooks/useCatalog';
import { useAppSelector } from '../../store/hooks';
import BookCard from '../../components/book/BookCard';
import { apiError } from '../../api/axiosClient';
import { useReadingPreferences } from './useReadingPreferences';
import { useRecommendations } from './useRecommendations';
import type { ReadingScope } from './recommendationTypes';

export default function ForYouSection() {
  const { token, user, bootstrapError } = useAppSelector((state) => state.auth);
  const scope: ReadingScope | null = user
    ? `account:${user.id}`
    : token || bootstrapError
      ? null
      : 'guest';
  const categories = useCategories();
  const preferences = useReadingPreferences(scope);
  const validIds = new Set((categories.data ?? []).map((category) => category.id));
  const preferredIds = categories.isSuccess
    ? preferences.categoryIds.filter((id) => validIds.has(id))
    : [];
  const recommendation = useRecommendations(
    scope,
    preferredIds,
    scope !== null && !categories.isPending,
  );
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState<{
    scope: ReadingScope | null;
    categoryIds: number[];
  }>({ scope, categoryIds: [] });
  const draftIds = draft.scope === scope ? draft.categoryIds : preferredIds;

  const openEditor = () => {
    setDraft({ scope, categoryIds: preferredIds });
    setEditing(true);
  };

  return (
    <section
      className="for-you-section panel"
      aria-labelledby="for-you-title"
    >
      <div className="section-heading">
        <div>
          <span className="eyebrow">GỢI Ý RIÊNG CHO BẠN</span>
          <h2 id="for-you-title">Dành cho bạn</h2>
          <p>
            {recommendation.data?.mode === 'PERSONALIZED'
              ? 'Dựa trên thể loại yêu thích và sách bạn đã quan tâm.'
              : 'Khám phá thêm những cuốn sách hay.'}
          </p>
        </div>
        <button
          className="button outline"
          type="button"
          onClick={openEditor}
          disabled={scope === null}
        >
          Chọn sở thích
        </button>
      </div>

      {editing && (
        <div className="for-you-preferences">
          <fieldset>
            <legend>Chọn tối đa 3 thể loại yêu thích</legend>
            {categories.isError ? (
              <p role="alert">Không tải được thể loại. Vui lòng thử lại sau.</p>
            ) : categories.isPending ? (
              <p role="status">Đang tải thể loại…</p>
            ) : (
              <div className="for-you-category-list">
                {(categories.data ?? []).map((category) => {
                  const checked = draftIds.includes(category.id);
                  return (
                    <label key={category.id}>
                      <input
                        type="checkbox"
                        checked={checked}
                        disabled={!checked && draftIds.length >= 3}
                        onChange={(event) =>
                          setDraft({
                            scope,
                            categoryIds: event.target.checked
                              ? [...draftIds, category.id]
                              : draftIds.filter((id) => id !== category.id),
                          })
                        }
                      />
                      {category.name}
                    </label>
                  );
                })}
              </div>
            )}
          </fieldset>
          <div className="for-you-actions">
            <button
              className="button outline"
              type="button"
              disabled={categories.isError || categories.isPending}
              onClick={() => setDraft({ scope, categoryIds: [] })}
            >
              Xóa lựa chọn
            </button>
            <button
              className="button"
              type="button"
              disabled={categories.isError || categories.isPending}
              onClick={() => {
                preferences.save(draftIds);
                setEditing(false);
              }}
            >
              Lưu sở thích
            </button>
            <button
              className="button outline"
              type="button"
              onClick={() => setEditing(false)}
            >
              Đóng
            </button>
          </div>
        </div>
      )}

      {bootstrapError && token ? (
        <div className="empty-state">
          <p role="alert">Không tải được tài khoản. Vui lòng đăng nhập lại hoặc thử lại.</p>
        </div>
      ) : token && !user ? (
        <p role="status">Đang kiểm tra tài khoản…</p>
      ) : recommendation.isPending ? (
        <p role="status">Đang tải gợi ý…</p>
      ) : recommendation.isError ? (
        <div className="empty-state">
          <p role="alert">{apiError(recommendation.error)}</p>
          <button
            className="button"
            type="button"
            onClick={() => void recommendation.refetch()}
          >
            Thử lại
          </button>
        </div>
      ) : recommendation.data.items.length ? (
        <div className="for-you-grid book-grid">
          {recommendation.data.items.slice(0, 5).map(({ book, reason }) => (
            <div className="for-you-item" key={book.id}>
              <BookCard book={book} trackingSource="CATALOG" />
              <p className="for-you-reason">{reason}</p>
            </div>
          ))}
        </div>
      ) : (
        <div className="empty-state">
          <p>Chưa có gợi ý phù hợp. Hãy thử chọn thể loại yêu thích nhé.</p>
        </div>
      )}
    </section>
  );
}
