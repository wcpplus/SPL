import farm2Request from "@/service/remoteRequests/Farm2Request";
import notice from "@/components/msg/FarmNotice";
import { RequestTypeEnum } from "@/types/commons/RequestTypeEnum";
import type { DataResponse } from "@/types/commons/DataResponse";
import type { KnowPopKeyEnum } from "@/types/knows/KnowPopKeyEnum";
function loadKnowPops(
  knowid: string,
  popKey: KnowPopKeyEnum,
  handle: (isHave: boolean) => void
) {
  farm2Request
    .submit("api/wknow/pop", RequestTypeEnum.post, null, { id: knowid })
    .then((response: DataResponse) => {
      if ((response.data as [string]).includes(popKey)) {
        handle(true);
      } else {
        handle(false);
      }
    })
    .catch((msg: string) => {
      notice.byError(msg); //报错
    });
}

export default { loadKnowPops };
