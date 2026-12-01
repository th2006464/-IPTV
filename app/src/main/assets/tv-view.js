(() => {
    if (location.origin !== 'https://static.hntv.tv' || !location.pathname.startsWith('/kds/')) return;
    if (document.getElementById('henan-iptv-layout')) return;
    const style = document.createElement('style');
    style.id = 'henan-iptv-layout';
    style.textContent = `
        body { min-width: 0 !important; }
        .tabBoxContent, .footer, #kdsIndexTab1 > .content,
        .commonTop header > :not(.login-form), .commonTop .login-form > :not(div) {
            display: none !important;
        }
        .commonTop, .commonTop .header-bg { height: 56px !important; }
        .commonTop header { width: 100% !important; left: 0 !important; transform: none !important; }
        #kdsIndexTab1 .playerContent {
            width: 100% !important;
            max-width: 1200px;
            display: grid !important;
            grid-template-columns: minmax(0, 1fr);
        }
        #kdsIndexTab1 .playerDesc, #kdsIndexTab1 .playerDesc h2,
        #kdsIndexTab1 .kdsProgramme { width: 100% !important; }
        #kdsIndexTab1 #vs {
            width: 100% !important;
            height: auto !important;
            aspect-ratio: 16 / 9;
        }
        @media (min-width: 800px) {
            #kdsIndexTab1 .playerContent { grid-template-columns: minmax(0, 1fr) 300px; }
        }
    `;
    document.head.appendChild(style);
})()
