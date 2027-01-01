// "← 회원 관리"가 마지막으로 보던 목록(검색어·상태·쪽)으로 돌아가게 한다. 탭을 오가거나 제재한 뒤에도 유지된다.
// 기억한 목록이 없으면 서버가 넣은 주소를 그대로 쓴다.
(function () {
    const STORAGE_KEY = 'memberListSearch';
    const LIST_PATH = '/admin/members';

    if (window.location.pathname === LIST_PATH) {
        sessionStorage.setItem(STORAGE_KEY, window.location.search);
        return;
    }
    const search = sessionStorage.getItem(STORAGE_KEY);
    if (search === null) return;
    document.querySelectorAll('[data-member-list-return]').forEach((link) => {
        link.href = LIST_PATH + search;
    });
})();
