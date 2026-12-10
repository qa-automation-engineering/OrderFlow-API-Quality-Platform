#!/usr/bin/env python3
"""Deliberately defective variants of OWN domain sources, isolated in temp directories."""
from pathlib import Path
import shutil, subprocess, tempfile, json, xml.etree.ElementTree as ET, sys
ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / 'core/src/main/java/io/orderflow/domain'
TEST = ROOT / 'core/src/test/java/io/orderflow/domain/DomainVerification.java'
MUTANTS = [
    ('M01-stock-conservation','Inventory.java','s.available - quantity, Math.addExact(s.reserved, quantity)','s.available - quantity, Math.addExact(s.reserved, quantity + 1)','INV-reserve-'),
    ('M02-payment-confirmation','Payment.java','approved ? l.requested : 0','approved ? l.requested - 1 : 0','PAY-approved-'),
    ('M03-cancellation-compensation','OrderSaga.java','if (s.cancellationRequested) yield compensate(state(Status.CANCELLATION_PENDING, s.reservation, Payment.CAPTURED, s.delivery, s));','if (false) yield compensate(state(Status.CANCELLATION_PENDING, s.reservation, Payment.CAPTURED, s.delivery, s));','SAGA-20'),
    ('M04-invalid-shipment','OrderSaga.java','require(s.delivery == Delivery.READY || s.delivery == Delivery.CANCEL_PENDING, s, e);','require(true, s, e);','SAGA-32'),
    ('M05-release-missing','OrderSaga.java','if (s.reservation == Reservation.HELD) return result(state(Status.CANCELLATION_PENDING, Reservation.RELEASE_PENDING, s.payment, s.delivery, s), Command.RELEASE_RESERVATION);','if (false) return result(state(Status.CANCELLATION_PENDING, Reservation.RELEASE_PENDING, s.payment, s.delivery, s), Command.RELEASE_RESERVATION);','SAGA-05'),
    ('M06-message-idempotency','Message.java','UUID.nameUUIDFromBytes((id + ":" + nextType).getBytes(StandardCharsets.UTF_8))','UUID.randomUUID()','MSG-stable-child-id'),
    ('M07-idempotency-scope','OrderRequest.java','(owner + "\\n" + sku + "\\n" + quantity + "\\n" + unitPrice)','(sku + "\\n" + quantity + "\\n" + unitPrice)','REQ-fingerprint-owner-change'),
    ('M08-invalid-delivery-cancel','Delivery.java','if (this != READY) throw new IllegalStateException("Cannot cancel " + this);','if (this != READY && this != SHIPPED) throw new IllegalStateException("Cannot cancel " + this);','DEL-cancel-SHIPPED'),
]

def main():
    results=[]
    for name,file,old,new,expected in MUTANTS:
        with tempfile.TemporaryDirectory(prefix='orderflow-domain-mutant-') as tmp:
            work=Path(tmp);src=work/'domain';shutil.copytree(DOMAIN,src);path=src/file;text=path.read_text()
            if text.count(old)!=1: raise RuntimeError(f'{name}: mutation anchor not unique')
            path.write_text(text.replace(old,new,1));classes=work/'classes';classes.mkdir();report=work/'test.xml'
            build=subprocess.run(['javac','--release','21','-encoding','UTF-8','-d',str(classes),*map(str,sorted(src.glob('*.java'))),str(TEST)],capture_output=True,text=True,timeout=60)
            if build.returncode: result={'id':name,'status':'INVALID_MUTANT','compiler_error':build.stderr[:2000]}
            else:
                run=subprocess.run(['java','-cp',str(classes),'io.orderflow.domain.DomainVerification',str(report)],capture_output=True,text=True,timeout=60)
                failed=[x.attrib['name'] for x in ET.parse(report).getroot().findall('testcase') if x.find('failure') is not None] if report.exists() else []
                killed=run.returncode!=0 and any(x.startswith(expected) for x in failed)
                result={'id':name,'status':'DETECTED' if killed else 'NOT_DETECTED','expected_test_prefix':expected,'failing_tests':failed,'compiled':True,'exit_code':run.returncode}
            results.append(result);print(name,result['status'],flush=True)
    result={'scope':'dependency-free domain mutation verification, not full service defect verification','total':len(results),'detected':sum(x['status']=='DETECTED' for x in results),'mutants':results}
    (ROOT/'reports/domain-mutation-results.json').write_text(json.dumps(result,indent=2)+'\n')
    print(f"Detected: {result['detected']}/{result['total']}")
    return result['detected']!=result['total']
if __name__=='__main__':raise SystemExit(main())
