const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const script = fs.readFileSync('app/src/main/assets/current-media.js', 'utf8');
const video = { paused: false, readyState: 4 };
const player = {
    $options: { name: 'kdsIndexTab1' },
    playUrl: 'https://example.org/live.m3u8',
    playTitle: '直播',
    showTrialEndModal: false,
    trialWatchedSeconds: 7,
    checkLoginStatus: () => true
};
const programme = { __vue__: { $options: {}, $parent: player }, querySelector: () => video };
const location = { origin: 'https://static.hntv.tv', pathname: '/kds/' };
const read = () => vm.runInNewContext(script, { URL, location, document: { querySelector: () => programme } });
assert.equal(read().url, player.playUrl);
assert.equal(read().seconds, 293);
player.playUrl = 'https://example.org/replay.mp4';
assert.equal(read().url, player.playUrl);
player.showTrialEndModal = true;
assert.equal(read(), null);
player.showTrialEndModal = false;
player.checkLoginStatus = () => false;
assert.equal(read(), null);
player.checkLoginStatus = () => true;
video.paused = true;
assert.equal(read(), null);
location.origin = 'https://example.org';
assert.equal(read(), null);
