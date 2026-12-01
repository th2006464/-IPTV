(() => {
    if (location.origin !== 'https://static.hntv.tv' || !location.pathname.startsWith('/kds/')) return null;
    const programme = document.querySelector('.kdsProgramme');
    for (let node = programme; node; node = node.parentElement) {
        for (let vm = node.__vue__; vm; vm = vm.$parent) {
            if (vm.$options.name !== 'kdsIndexTab1') continue;
            const video = node.querySelector('video') || document.querySelector('#vs video');
            if (!video || video.paused || video.readyState < 2 || !vm.playUrl ||
                vm.showTrialEndModal || !vm.checkLoginStatus() || vm.trialWatchedSeconds >= 300) return null;
            const url = new URL(vm.playUrl);
            if (url.protocol !== 'https:') return null;
            return { url: url.href, title: vm.playTitle, seconds: 300 - vm.trialWatchedSeconds };
        }
    }
    return null;
})()
