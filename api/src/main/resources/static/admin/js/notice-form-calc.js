// 시스템 공지를 보내기 전에 보여 줄 이동할 곳 안내와 확인 문구.
const NoticeFormCalc = (() => {
    const hostOf = (link) => {
        try {
            return new URL(link).host;
        } catch {
            return null;
        }
    };

    const isExternal = (link) => link.startsWith('https://') && hostOf(link) !== null;

    const appPathLineOf = (label, path) =>
        label ? `누르면 앱의 '${label}' 화면(${path})으로 갑니다.` : `누르면 앱의 ${path} 화면으로 갑니다.`;

    const externalLineOf = (label, url) => {
        const destination = label ? `'${label}'(${hostOf(url)})` : `외부 사이트(${hostOf(url)})`;
        return `누르면 ${destination} 페이지로 갑니다.\n주소: ${url}`;
    };

    // label 은 목록에서 고른 항목 이름이고, 직접 입력이면 비어 있다.
    const destinationOf = ({ label, link }) => {
        const trimmed = (link ?? '').trim();
        if (!trimmed) return '누르면 앱만 열립니다.';
        if (trimmed.startsWith('/')) return appPathLineOf(label, trimmed);
        if (isExternal(trimmed)) return externalLineOf(label, trimmed);
        return `보낼 수 없는 링크입니다: ${trimmed}\n/로 시작하는 앱 경로나 https://로 시작하는 주소를 넣으세요.`;
    };

    const confirmMessageOf = (selection) => [
        '정상 회원 전원에게 보냅니다. 되돌릴 수 없습니다.',
        destinationOf(selection),
        '보낼까요?',
    ].join('\n');

    return { destinationOf, confirmMessageOf, isExternal };
})();

if (typeof module !== 'undefined') module.exports = NoticeFormCalc;
