require "json"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))

Pod::Spec.new do |s|
  s.name         = "react-native-text-extractor"
  s.version      = package["version"]
  s.summary      = package["description"]
  s.license      = package["license"]
  s.author       = "Mahesh Antroliya"
  s.homepage     = "https://github.com/mahesh-antroliya/react-native-text-extractor"
  s.source       = { :git => "#{s.homepage}.git", :tag => "v#{s.version}" }
  s.platform     = :ios, "15.1"
  s.swift_version = "5.9"
  s.source_files = "ios/{Core,Bridge}/**/*.{h,mm,swift}"
  s.private_header_files = "ios/Bridge/**/*.h"
  s.frameworks   = "UIKit", "Vision", "VisionKit", "ImageIO"

  install_modules_dependencies(s)
end
