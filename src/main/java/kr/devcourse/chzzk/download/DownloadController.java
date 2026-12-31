package kr.devcourse.chzzk.download;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 앱 받기 안내(비로그인 공개). 데스크톱 설치 파일은 서버에 두지 않고 GitHub Releases 로, iPhone 앱은 App Store 로 링크한다.
 * 계약: SPEC-download-page.md
 */
@Controller
class DownloadController {

    private final DesktopDownloads downloads;
    private final MobileDownloads mobile;

    DownloadController(DesktopDownloads downloads, MobileDownloads mobile) {
        this.downloads = downloads;
        this.mobile = mobile;
    }

    @GetMapping("/download")
    String page(Model model) {
        model.addAttribute("downloads", downloads);
        model.addAttribute("mobile", mobile);
        return "download/index";
    }
}
