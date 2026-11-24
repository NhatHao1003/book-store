export type ClientEvent = {
  eventId: string;
} & (
  | { eventType: 'BOOK_VIEW' | 'RECOMMENDATION_CLICK'; bookId: number; source: 'CATALOG' | 'SEARCH' | 'CHAT' }
  | { eventType: 'SEARCH_SUBMITTED'; query: string; searchMode: 'keyword' | 'semantic'; source: 'SEARCH' }
);

export interface Analytics {
  from: string;
  to: string;
  timezone: string;
  summary: {
    activeVisitors: number; bookViews: number; searches: number; cartAdds: number;
    ordersCreated: number; chatMessages: number; recommendationClicks: number;
  };
  daily: { day: string; bookViews: number; searches: number; chatMessages: number }[];
  topBooks: { bookId: number; title: string; views: number }[];
  topQueries: { query: string; searchMode: string; total: number }[];
  engagement: {
    policyVersion: string;
    totalScore: number;
    actions: { eventType: string; weight: number; count: number; score: number }[];
  };
}
