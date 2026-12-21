const { describe, test } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');

const NoticeFormCalc = require(path.join(__dirname, '../../main/resources/static/admin/js/notice-form-calc.js'));

const NOTION = 'https://absorbed-platypus-f50.notion.site/abc?source=copy_link';

describe('destinationOf', () => {
    test('링크가 없으면 앱만 열린다고 알린다', () => {
        assert.equal(NoticeFormCalc.destinationOf({ label: '', link: '  ' }), '누르면 앱만 열립니다.');
        assert.equal(NoticeFormCalc.destinationOf({ label: '', link: undefined }), '누르면 앱만 열립니다.');
    });

    test('앱 경로는 고른 항목 이름과 경로를 같이 보여 준다', () => {
        assert.equal(
            NoticeFormCalc.destinationOf({ label: '이번 주 퀴즈', link: '/quiz/current/' }),
            "누르면 앱의 '이번 주 퀴즈' 화면(/quiz/current/)으로 갑니다.",
        );
        assert.equal(
            NoticeFormCalc.destinationOf({ label: '', link: '/records/' }),
            '누르면 앱의 /records/ 화면으로 갑니다.',
        );
    });

    test('외부 주소는 도메인과 전체 주소를 보여 준다', () => {
        assert.equal(
            NoticeFormCalc.destinationOf({ label: '공지사항 목록 (노션)', link: NOTION }),
            `누르면 '공지사항 목록 (노션)'(absorbed-platypus-f50.notion.site) 페이지로 갑니다.\n주소: ${NOTION}`,
        );
        assert.equal(
            NoticeFormCalc.destinationOf({ label: '', link: NOTION }),
            `누르면 외부 사이트(absorbed-platypus-f50.notion.site) 페이지로 갑니다.\n주소: ${NOTION}`,
        );
    });

    test('앱 경로도 https 주소도 아니면 보낼 수 없다고 알린다', () => {
        const hint = '/로 시작하는 앱 경로나 https://로 시작하는 주소를 넣으세요.';
        assert.equal(NoticeFormCalc.destinationOf({ label: '', link: 'quiz/current' }), `보낼 수 없는 링크입니다: quiz/current\n${hint}`);
        assert.equal(NoticeFormCalc.destinationOf({ label: '', link: 'http://example.com/' }), `보낼 수 없는 링크입니다: http://example.com/\n${hint}`);
    });
});

describe('confirmMessageOf', () => {
    test('전원 발송 경고, 이동할 곳, 질문 순서로 묶는다', () => {
        assert.equal(
            NoticeFormCalc.confirmMessageOf({ label: '', link: '' }),
            '정상 회원 전원에게 보냅니다. 되돌릴 수 없습니다.\n누르면 앱만 열립니다.\n보낼까요?',
        );
    });
});

describe('isExternal', () => {
    test('https 주소만 외부로 본다', () => {
        assert.equal(NoticeFormCalc.isExternal(NOTION), true);
        assert.equal(NoticeFormCalc.isExternal('/quiz/current/'), false);
        assert.equal(NoticeFormCalc.isExternal('http://example.com/'), false);
    });
});
