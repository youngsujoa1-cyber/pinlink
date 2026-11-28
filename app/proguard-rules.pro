# PinLink R8 규칙 (v1.1.0)
#
# 지금은 앱이 리플렉션으로 이름을 찾는 클래스가 없어 추가 규칙이 필요 없다.
# (Firebase/Firestore SDK 대신 REST(OkHttp 없이 HttpURLConnection)로만 통신하고,
#  지도는 WebView + 자산 HTML, 광고는 play-services-ads 가 자체 소비 규칙을 갖는다.)
#
# 릴리스에서 특정 클래스·메서드가 사라져 문제가 생기면 여기에 -keep 을 추가한다.
