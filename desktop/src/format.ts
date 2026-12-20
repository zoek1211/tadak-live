/** 화면 시각 표시: 웹과 같은 yyyy-MM-dd HH:mm, 서울 시간. */
const SEOUL = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Seoul",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

/** 화면에 보이는 시각 글자(yyyy-MM-dd HH:mm, 서울 시간). */
export function formatTime(iso: string): string {
  const parts = Object.fromEntries(SEOUL.formatToParts(new Date(iso)).map((p) => [p.type, p.value]));
  return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}`;
}

/**
 * <time datetime="…"> 에 넣는 기계가 읽는 시각(ISO 8601, UTC, 밀리초까지).
 * 화면 글자는 사람용으로 서울 시간 분까지만 보여 주므로, 정확한 시각은 이 속성에 따로 남긴다(웹 템플릿의 th:datetime 과 같은 역할).
 * 서버가 이상한 값을 보내 날짜로 읽을 수 없으면 toISOString() 이 예외를 던지므로 받은 글자를 그대로 둔다(화면이 깨지지 않게)
 */
export function machineTime(iso: string): string {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : date.toISOString();
}

/** formatTime 글자와 machineTime 속성을 함께 단 <time> 요소. 목록·플레이어가 같이 쓴다 */
export function timeElement(iso: string): HTMLTimeElement {
  const node = document.createElement("time");
  node.dateTime = machineTime(iso);
  node.textContent = formatTime(iso);
  return node;
}
